/**
 * End-to-end test for the APK builder pipeline (no database needed).
 *
 * Exercises the REAL pipeline: template copy -> placeholder injection ->
 * asset bundling -> Gradle assembleRelease -> signature verification.
 * Run with:
 *
 *   ANDROID_HOME=/path/to/sdk JAVA_HOME=/path/to/jdk17 \
 *     npx tsx scripts/build-test-wrapper.ts
 *
 * On success it prints the produced APK path and its sha256, proving the
 * server-side "menu -> standalone APK" builder actually works.
 */
import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { mkdir, writeFile, stat } from 'node:fs/promises';
import path from 'node:path';
import { config } from '../src/config/env';
import { generateWrapperProject, deriveApplicationId } from '../src/modules/apkbuild/template';

const FIXTURE_HTML = `<!doctype html>
<html dir="rtl" lang="fa" data-theme="light">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>کافه روزن — منو</title>
<style>
  body { font-family: sans-serif; background: #f4f6f5; color: #1d2420; margin: 0; padding: 24px; }
  h1 { color: #0e7c4a; text-align: center; }
  .item { background: #fff; border-radius: 16px; padding: 16px; margin: 12px auto; max-width: 480px; box-shadow: 0 1px 3px rgba(0,0,0,.08); }
  .price { color: #0e7c4a; font-weight: bold; }
</style>
</head>
<body>
<h1>کافه روزن</h1>
<div class="item"><h2>قهوه لته</h2><p>شیر و اسپرسو</p><p class="price">۱۲۰٬۰۰۰ تومان</p></div>
<div class="item"><h2>چای ماسالا</h2><p class="price">۸۵٬۰۰۰ تومان</p></div>
</body>
</html>`;

async function main(): Promise<void> {
  if (!config.apkBuilder.androidHome) {
    console.error('ANDROID_HOME is not set — refusing to run the E2E build.');
    process.exit(2);
  }
  const workspace = path.resolve(config.apkBuilder.buildsDir, 'e2e');
  await mkdir(workspace, { recursive: true });

  const buildId = 'e2e0001test';
  const appName = 'کافه روزن';
  const applicationId = deriveApplicationId(appName, buildId);
  console.log('applicationId =', applicationId);

  const projectDir = await generateWrapperProject({
    buildId,
    appName,
    applicationId,
    primaryColorHex: '#0E7C4A',
    locale: 'fa',
    menuHtmlLight: FIXTURE_HTML,
    iconPng: undefined,
    workspaceRoot: path.resolve(config.apkBuilder.buildsDir),
  });
  console.log('project generated at', projectDir);

  // Signing: dedicated E2E keystore (generated once, kept out of the repo).
  const keystoreDir = path.join(path.resolve(config.apkBuilder.buildsDir), 'e2e-keystore');
  await mkdir(keystoreDir, { recursive: true });
  const keystorePath = path.join(keystoreDir, 'e2e-wrapper.keystore');
  const storePassword = 'e2eTestOnlyPassword1';
  if (!existsSync(keystorePath)) {
    execFileSync('keytool', [
      '-genkeypair', '-v',
      '-keystore', keystorePath,
      '-alias', 'menuchi-wrapper',
      '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000',
      '-storepass', storePassword, '-keypass', storePassword,
      '-dname', 'CN=MENUCHI E2E Wrapper, OU=MENUCHI, O=MENUCHI, L=Tehran, C=IR',
    ], { stdio: 'pipe' });
  }
  await writeFile(
    path.join(projectDir, 'keystore.properties'),
    `storeFile=${keystorePath}\nstorePassword=${storePassword}\nkeyAlias=menuchi-wrapper\nkeyPassword=${storePassword}\n`,
  );

  // Real Gradle build (same wrapper as production builds use).
  const env: NodeJS.ProcessEnv = {
    ...process.env,
    ANDROID_HOME: config.apkBuilder.androidHome,
    JAVA_HOME: config.apkBuilder.javaHome || process.env.JAVA_HOME || '',
  };
  console.log('running ./gradlew :app:assembleRelease ...');
  const result = spawnGradle(projectDir, env);
  if (result.code !== 0) {
    console.error('GRADLE FAILED:\n', result.output.slice(-4000));
    process.exit(1);
  }

  const apkPath = path.join(projectDir, 'app', 'build', 'outputs', 'apk', 'release', 'app-release.apk');
  if (!existsSync(apkPath)) {
    console.error('APK not found after successful build!');
    process.exit(1);
  }

  // Signature verification with the same tool the worker uses.
  const apksigner = path.join(config.apkBuilder.androidHome, 'build-tools', '34.0.0', 'apksigner');
  const verify = spawn(apksigner, ['verify', '--print-certs', apkPath]);
  if (verify.code !== 0) {
    console.error('apksigner FAILED:\n', verify.output.slice(-2000));
    process.exit(1);
  }

  const info = await stat(apkPath);
  const sha = execFileSync('sha256sum', [apkPath], { encoding: 'utf8' }).split(' ')[0];
  console.log('\n=== E2E WRAPPER BUILD OK ===');
  console.log('apk  :', apkPath);
  console.log('size :', info.size, 'bytes');
  console.log('sha256:', sha);
}

function spawnGradle(cwd: string, env: NodeJS.ProcessEnv): { code: number; output: string } {
  try {
    const out = execFileSync('./gradlew', [':app:assembleRelease', '--no-daemon'], {
      cwd,
      env,
      encoding: 'utf8',
      maxBuffer: 32 * 1024 * 1024,
      timeout: 9 * 60 * 1000,
    });
    return { code: 0, output: out };
  } catch (error) {
    const err = error as { status?: number; stdout?: string; stderr?: string; message?: string };
    return {
      code: err.status ?? -1,
      output: `${err.stdout ?? ''}\n${err.stderr ?? ''}\n${err.message ?? ''}`,
    };
  }
}

function spawn(apksigner: string, args: string[]): { code: number; output: string } {
  try {
    const out = execFileSync(apksigner, args, { encoding: 'utf8', maxBuffer: 4 * 1024 * 1024 });
    return { code: 0, output: out };
  } catch (error) {
    const err = error as { status?: number; stdout?: string; stderr?: string };
    return { code: err.status ?? -1, output: `${err.stdout ?? ''}\n${err.stderr ?? ''}` };
  }
}

void main();
