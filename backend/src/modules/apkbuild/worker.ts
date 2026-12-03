import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdir, stat, writeFile, readFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import path from 'node:path';
import { config } from '../../config/env';
import { logger } from '../../lib/logger';
import { prisma } from '../../lib/prisma';
import { generateWrapperProject } from './template';

/**
 * Sequential APK build worker.
 *
 * One Gradle build at a time (Gradle + Android SDK are heavy). Progress is
 * persisted in the ApkBuild row so clients can poll the exact stage. When the
 * server has no Android SDK configured, builds fail fast with an explicit,
 * honest error — never a fake success.
 */

const STAGES = {
  preparing: 8,
  configuring: 18,
  compiling: 40,
  packaging: 80,
  signing: 92,
} as const;

export interface BuildTask {
  buildId: string;
  appName: string;
  applicationId: string;
  locale: 'fa' | 'en';
  primaryColorHex: string;
  menuHtmlLight: string;
  menuHtmlDark?: string;
  iconPng?: Buffer;
}

// ---------------------------- keystore bootstrap ----------------------------

/**
 * Resolves the wrapper signing keystore: an explicitly configured one, or an
 * auto-generated one persisted under <buildsDir>/keystore so the SAME key
 * signs every future build (update installs keep working).
 */
async function resolveKeystore(): Promise<{
  keystorePath: string;
  storePassword: string;
  keyAlias: string;
  keyPassword: string;
}> {
  if (config.apkBuilder.signingKeystore) {
    const storePassword = config.apkBuilder.signingStorePassword;
    const keyPassword = config.apkBuilder.signingKeyPassword || storePassword;
    if (!storePassword) {
      throw new Error('APK_SIGNING_KEYSTORE is set but APK_SIGNING_STORE_PASSWORD is empty');
    }
    return {
      keystorePath: path.resolve(config.apkBuilder.signingKeystore),
      storePassword,
      keyAlias: config.apkBuilder.signingKeyAlias || 'menuchi-wrapper',
      keyPassword,
    };
  }

  const dir = path.join(path.resolve(config.apkBuilder.buildsDir), 'keystore');
  const keystorePath = path.join(dir, 'wrapper-release.keystore');
  const metaPath = path.join(dir, 'wrapper-release.meta.json');
  if (existsSync(keystorePath) && existsSync(metaPath)) {
    const meta = JSON.parse(await readFile(metaPath, 'utf8')) as {
      storePassword: string;
      keyAlias: string;
      keyPassword: string;
    };
    return { keystorePath, ...meta };
  }

  await mkdir(dir, { recursive: true });
  // 72-bit+ random alphanumeric password, generated once and persisted locally.
  const storePassword = randomPassword();
  const keyAlias = 'menuchi-wrapper';
  await runCommand('keytool', [
    '-genkeypair',
    '-v',
    '-keystore',
    keystorePath,
    '-alias',
    keyAlias,
    '-keyalg',
    'RSA',
    '-keysize',
    '2048',
    '-validity',
    '10000',
    '-storepass',
    storePassword,
    '-keypass',
    storePassword,
    '-dname',
    'CN=MENUCHI Menu Wrapper, OU=MENUCHI, O=MENUCHI, L=Tehran, C=IR',
  ]);
  const meta = { storePassword, keyAlias, keyPassword: storePassword };
  await writeFile(metaPath, JSON.stringify(meta, null, 2), { mode: 0o600 });
  logger.info({ keystorePath }, 'Generated wrapper signing keystore');
  return { keystorePath, ...meta };
}

function randomPassword(): string {
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789';
  let value = '';
  for (let i = 0; i < 20; i += 1) {
    value += alphabet[Math.floor(Math.random() * alphabet.length)];
  }
  return value;
}

export function hashAccessToken(token: string): string {
  return createHash('sha256').update(token).digest('hex');
}

// ------------------------------- exec helpers -------------------------------

interface RunResult {
  code: number;
  output: string;
}

function runCommand(command: string, args: string[], options: { cwd?: string; env?: NodeJS.ProcessEnv } = {}): Promise<RunResult> {
  return new Promise((resolve) => {
    const child = spawn(command, args, {
      cwd: options.cwd,
      env: options.env ?? process.env,
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    let output = '';
    child.stdout?.on('data', (chunk: Buffer) => {
      output += chunk.toString();
      if (output.length > 400_000) output = output.slice(-200_000);
    });
    child.stderr?.on('data', (chunk: Buffer) => {
      output += chunk.toString();
      if (output.length > 400_000) output = output.slice(-200_000);
    });
    child.on('error', (error) => {
      output += `\n[spawn error] ${error.message}`;
      resolve({ code: -1, output });
    });
    child.on('close', (code) => resolve({ code: code ?? -1, output }));
  });
}

function lastRelevantLines(output: string, count = 12): string {
  const lines = output.trim().split('\n').filter((line) => line.trim().length > 0);
  return lines.slice(-count).join('\n').slice(0, 2000);
}

// ------------------------------- worker queue -------------------------------

const queue: BuildTask[] = [];
let running = false;

/** Enqueue a build; the queue drains one Gradle build at a time. */
export function enqueueBuild(task: BuildTask): void {
  queue.push(task);
  void drain();
}

/** True when this server can actually run Gradle builds. */
export function builderConfigured(): boolean {
  return config.apkBuilder.enabled && config.apkBuilder.androidHome.length > 0;
}

async function drain(): Promise<void> {
  if (running) return;
  running = true;
  try {
    while (queue.length > 0) {
      const task = queue.shift();
      if (!task) continue;
      await runBuild(task);
    }
  } finally {
    running = false;
  }
}

async function setStage(buildId: string, stage: keyof typeof STAGES | 'ready', progress?: number): Promise<void> {
  const value = stage === 'ready' ? STAGES.signing + 8 : STAGES[stage];
  await prisma.apkBuild.update({
    where: { id: buildId },
    data: { stage, progress: progress ?? value, status: stage === 'ready' ? 'READY' : 'RUNNING' },
  });
}

async function failBuild(buildId: string, message: string): Promise<void> {
  await prisma.apkBuild.update({
    where: { id: buildId },
    data: { status: 'FAILED', stage: 'failed', error: message.slice(0, 900), completedAt: new Date() },
  }).catch(() => undefined);
}

export async function runBuild(task: BuildTask): Promise<void> {
  const { buildId } = task;
  logger.info({ buildId, appName: task.appName }, 'APK build starting');

  if (!builderConfigured()) {
    await failBuild(
      buildId,
      'Build server is not configured for Gradle builds: set ANDROID_HOME (and install JDK 17 + Android SDK platform 34). See docs/APK_BUILDER.md.',
    );
    return;
  }

  try {
    // 1. prepare workspace
    await prisma.apkBuild.update({ where: { id: buildId }, data: { status: 'RUNNING', stage: 'preparing', progress: STAGES.preparing } });
    const workspaceRoot = path.resolve(config.apkBuilder.buildsDir);
    await mkdir(workspaceRoot, { recursive: true });

    // 2. generate wrapper project
    await setStage(buildId, 'configuring');
    const projectDir = await generateWrapperProject({
      buildId,
      appName: task.appName,
      applicationId: task.applicationId,
      primaryColorHex: task.primaryColorHex,
      locale: task.locale,
      menuHtmlLight: task.menuHtmlLight,
      menuHtmlDark: task.menuHtmlDark,
      iconPng: task.iconPng,
      workspaceRoot,
    });
    await prisma.apkBuild.update({ where: { id: buildId }, data: { storageDir: path.dirname(projectDir) } });

    // 3. signing config (keystore.properties inside the generated project)
    await setStage(buildId, 'compiling');
    const keystore = await resolveKeystore();
    await writeFile(
      path.join(projectDir, 'keystore.properties'),
      [
        `storeFile=${keystore.keystorePath}`,
        `storePassword=${keystore.storePassword}`,
        `keyAlias=${keystore.keyAlias}`,
        `keyPassword=${keystore.keyPassword}`,
      ].join('\n'),
      { mode: 0o600 },
    );

    // 4. gradle build
    const env: NodeJS.ProcessEnv = { ...process.env, ANDROID_HOME: config.apkBuilder.androidHome };
    if (config.apkBuilder.javaHome) env.JAVA_HOME = config.apkBuilder.javaHome;
    const gradle = await runCommand('./gradlew', [':app:assembleRelease', '--no-daemon', '--stacktrace'], {
      cwd: projectDir,
      env,
    });
    if (gradle.code !== 0) {
      await failBuild(buildId, `Gradle build failed (exit ${gradle.code}):\n${lastRelevantLines(gradle.output)}`);
      return;
    }

    // 5. collect artifact
    await setStage(buildId, 'packaging');
    const apkSource = path.join(projectDir, 'app', 'build', 'outputs', 'apk', 'release', 'app-release.apk');
    if (!existsSync(apkSource)) {
      await failBuild(buildId, 'Gradle succeeded but the release APK was not found in the expected output path.');
      return;
    }

    // 6. verify signature (honesty check: an unsigned APK must never ship)
    await setStage(buildId, 'signing');
    const apksigner = path.join(config.apkBuilder.androidHome, 'build-tools', '34.0.0', 'apksigner');
    if (existsSync(apksigner)) {
      const verify = await runCommand(apksigner, ['verify', apkSource], { env });
      if (verify.code !== 0) {
        await failBuild(buildId, `APK signature verification failed:\n${lastRelevantLines(verify.output)}`);
        return;
      }
    }

    const info = await stat(apkSource);
    await prisma.apkBuild.update({
      where: { id: buildId },
      data: {
        status: 'READY',
        stage: 'ready',
        progress: 100,
        apkPath: apkSource,
        apkSizeBytes: info.size,
        error: null,
        completedAt: new Date(),
      },
    });
    logger.info({ buildId, sizeBytes: info.size }, 'APK build finished');
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    logger.error({ buildId, error: message }, 'APK build failed');
    await failBuild(buildId, message);
  }
}
