import { mkdir, cp, rm, writeFile, readFile, readdir } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import path from 'node:path';
import { config } from '../../config/env';
import { slugify } from '../../lib/slug';

/**
 * Generates the standalone "menu wrapper" Android project for one build.
 *
 * The committed template lives in backend/apk-template. Generating a project
 * means: copying the template into a per-build workspace and replacing the
 * __PLACEHOLDER__ markers (applicationId, app name, primary color), writing
 * the bundled menu HTML files into assets/ and, when provided, replacing the
 * adaptive launcher icons with the user's PNG.
 *
 * The generated project is fully self-contained: `./gradlew :app:assembleRelease`
 * inside it produces the APK. It renders ONLY the bundled menu — no network
 * content, no server calls, no other business's data.
 */

export interface WrapperProjectOptions {
  buildId: string;
  appName: string;
  applicationId: string;
  primaryColorHex: string;
  locale: 'fa' | 'en';
  menuHtmlLight: string;
  menuHtmlDark?: string;
  iconPng?: Buffer;
  workspaceRoot: string;
}

const DEFAULT_PRIMARY = '#0E7C4A';

/** Resolves the committed template directory (overridable via APK_TEMPLATE_DIR). */
export function templateDir(): string {
  if (config.apkBuilder.templateDir) return path.resolve(config.apkBuilder.templateDir);
  // backend/src/modules/apkbuild -> backend/apk-template
  return path.resolve(__dirname, '..', '..', '..', 'apk-template');
}

/** Stable Android applicationId segment from the business/app name. */
export function appIdSegment(appName: string): string {
  const base = slugify(appName).replace(/-/g, '_');
  let cleaned = base.replace(/[^a-z0-9_]/g, '');
  // Java package segments must start with a letter.
  if (/^[0-9]/.test(cleaned)) cleaned = `b${cleaned}`;
  return cleaned.length >= 2 ? cleaned.slice(0, 24) : 'mybusiness';
}

/**
 * applicationId is derived from the app name plus a short stable suffix of the
 * build id so that: (a) rebuilds of the SAME business keep the SAME id and can
 * install as updates, (b) two businesses with the same name never collide on
 * one device.
 */
export function deriveApplicationId(appName: string, buildId: string): string {
  const segment = appIdSegment(appName);
  const suffix = buildId.replace(/[^a-z0-9]/gi, '').slice(-6).toLowerCase();
  const safeSuffix = suffix.replace(/^[0-9]/, 'm$&') || 'm000001';
  return `ir.menuchi.menu.${segment}.${safeSuffix}`;
}

function escapeXml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

/** Copies the template and injects all build-specific files and placeholders. */
export async function generateWrapperProject(options: WrapperProjectOptions): Promise<string> {
  const source = templateDir();
  if (!existsSync(source)) {
    throw new Error(`APK template directory not found at ${source}`);
  }
  const projectDir = path.join(options.workspaceRoot, options.buildId, 'project');
  await rm(path.join(options.workspaceRoot, options.buildId), { recursive: true, force: true });
  await mkdir(path.join(options.workspaceRoot, options.buildId), { recursive: true });
  await cp(source, projectDir, { recursive: true });

  const primary = /^#[0-9a-fA-F]{6}$/.test(options.primaryColorHex)
    ? options.primaryColorHex
    : DEFAULT_PRIMARY;

  // 1. Gradle: applicationId + namespace
  const gradlePath = path.join(projectDir, 'app', 'build.gradle.kts');
  const gradle = await readFile(gradlePath, 'utf8');
  await writeFile(
    gradlePath,
    gradle.replace(/__APPLICATION_ID__/g, options.applicationId),
    'utf8',
  );

  // 2. App name
  const stringsPath = path.join(projectDir, 'app', 'src', 'main', 'res', 'values', 'strings.xml');
  const strings = await readFile(stringsPath, 'utf8');
  await writeFile(
    stringsPath,
    strings.replace(/__APP_NAME__/g, escapeXml(options.appName)),
    'utf8',
  );

  // 3. Primary color (status bar + adaptive icon background)
  const colorsPath = path.join(projectDir, 'app', 'src', 'main', 'res', 'values', 'colors.xml');
  const colors = await readFile(colorsPath, 'utf8');
  await writeFile(
    colorsPath,
    colors.replace(/__PRIMARY_COLOR__/g, primary),
    'utf8',
  );

  // 4. Bundled menu HTML (light required, dark optional)
  const assetsDir = path.join(projectDir, 'app', 'src', 'main', 'assets');
  await mkdir(assetsDir, { recursive: true });
  await writeFile(path.join(assetsDir, 'menu-light.html'), options.menuHtmlLight, 'utf8');
  await writeFile(
    path.join(assetsDir, 'menu-dark.html'),
    options.menuHtmlDark ?? options.menuHtmlLight,
    'utf8',
  );

  // 5. Optional user launcher icon: plain PNG mipmaps replace the adaptive
  //    vector icon so the user's artwork shows exactly as uploaded.
  if (options.iconPng && options.iconPng.length > 0) {
    const resDir = path.join(projectDir, 'app', 'src', 'main', 'res');
    for (const name of ['ic_launcher.xml', 'ic_launcher_round.xml']) {
      const adaptive = path.join(resDir, 'mipmap-anydpi-v26', name);
      if (existsSync(adaptive)) await rm(adaptive);
    }
    const mipmapDir = path.join(resDir, 'mipmap-xxxhdpi');
    await mkdir(mipmapDir, { recursive: true });
    await writeFile(path.join(mipmapDir, 'ic_launcher.png'), options.iconPng);
    await writeFile(path.join(mipmapDir, 'ic_launcher_round.png'), options.iconPng);
  }

  // (Content locale is carried by the HTML itself via dir/lang attributes.)

  // Make the gradle wrapper executable (copied files may lose the +x bit).
  const gradlew = path.join(projectDir, 'gradlew');
  if (existsSync(gradlew)) {
    await writeFile(gradlew, await readFile(gradlew, 'utf8'), { mode: 0o755 });
  }

  return projectDir;
}

/** Lists the generated project root (diagnostics + tests). */
export async function listProjectFiles(projectDir: string): Promise<string[]> {
  const root = path.join(projectDir, 'app', 'src', 'main');
  const files: string[] = [];
  async function walk(dir: string, prefix: string): Promise<void> {
    for (const entry of await readdir(dir, { withFileTypes: true })) {
      if (entry.isDirectory()) {
        await walk(path.join(dir, entry.name), `${prefix}${entry.name}/`);
      } else {
        files.push(`${prefix}${entry.name}`);
      }
    }
  }
  await walk(root, 'app/src/main/');
  return files.sort();
}
