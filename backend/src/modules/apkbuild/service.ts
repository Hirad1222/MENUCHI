import { randomBytes } from 'node:crypto';
import path from 'node:path';
import { rm } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import { config } from '../../config/env';
import { prisma } from '../../lib/prisma';
import { logger } from '../../lib/logger';
import type { CreateApkBuildInput } from './schema';
import { deriveApplicationId } from './template';
import { enqueueBuild, hashAccessToken, builderConfigured } from './worker';

/**
 * APK build service: create (anonymous, rate-limited upstream), status polling
 * with access-token check, artifact download resolution and TTL cleanup.
 *
 * Isolation model: a build is identified by (id, accessToken). Only the SHA-256
 * hash of the token is stored; every poll/download request must present the
 * exact token, so nobody can enumerate or fetch someone else's APK.
 */

const IDLE_STATUSES = ['QUEUED', 'RUNNING'] as const;

export interface CreatedBuild {
  id: string;
  accessToken: string;
  status: string;
  stage: string;
  progress: number;
}

export interface BuildStatus {
  id: string;
  status: 'QUEUED' | 'RUNNING' | 'READY' | 'FAILED';
  stage: string;
  progress: number;
  error: string | null;
  appName: string;
  applicationId: string;
  sizeBytes: number | null;
  downloadUrl: string | null;
  expiresAt: Date;
  createdAt: Date;
}

export async function createBuild(input: CreateApkBuildInput, clientIp?: string): Promise<CreatedBuild> {
  // Housekeeping: drop expired rows + artifacts before accepting new work.
  await cleanupExpired();

  const accessToken = randomBytes(32).toString('hex');
  const row = await prisma.apkBuild.create({
    data: {
      appName: input.appName,
      applicationId: 'pending', // replaced below once the id exists
      accessTokenHash: hashAccessToken(accessToken),
      clientIp: clientIp ?? null,
      expiresAt: new Date(Date.now() + config.apkBuilder.ttlHours * 3_600_000),
    },
  });

  const applicationId = deriveApplicationId(input.appName, row.id);
  await prisma.apkBuild.update({ where: { id: row.id }, data: { applicationId } });

  if (!builderConfigured()) {
    // Honest fail-fast: without an SDK the build can never succeed.
    logger.warn({ buildId: row.id }, 'APK build rejected: builder not configured');
    await enqueueBuild({
      buildId: row.id,
      appName: input.appName,
      applicationId,
      locale: input.locale,
      primaryColorHex: '#0E7C4A',
      menuHtmlLight: input.menuHtmlLight,
      menuHtmlDark: input.menuHtmlDark,
      iconPng: input.iconBase64 ? decodeIcon(input.iconBase64) : undefined,
    });
    return { id: row.id, accessToken, status: 'QUEUED', stage: 'queued', progress: 0 };
  }

  enqueueBuild({
    buildId: row.id,
    appName: input.appName,
    applicationId,
    locale: input.locale,
    primaryColorHex: '#0E7C4A',
    menuHtmlLight: input.menuHtmlLight,
    menuHtmlDark: input.menuHtmlDark,
    iconPng: input.iconBase64 ? decodeIcon(input.iconBase64) : undefined,
  });

  return { id: row.id, accessToken, status: 'QUEUED', stage: 'queued', progress: 0 };
}

function decodeIcon(iconBase64: string): Buffer {
  const body = iconBase64.startsWith('data:') ? iconBase64.slice(iconBase64.indexOf(',') + 1) : iconBase64;
  return Buffer.from(body.replace(/\s+/g, ''), 'base64');
}

function toStatus(row: Record<string, unknown>): BuildStatus {
  const status = row.status as BuildStatus['status'];
  const sizeBytes = (row.apkSizeBytes as number | null) ?? null;
  return {
    id: row.id as string,
    status,
    stage: row.stage as string,
    progress: row.progress as number,
    error: (row.error as string | null) ?? null,
    appName: row.appName as string,
    applicationId: row.applicationId as string,
    sizeBytes,
    downloadUrl: status === 'READY' ? `/api/apk-builds/${row.id as string}/download` : null,
    expiresAt: row.expiresAt as Date,
    createdAt: row.createdAt as Date,
  };
}

/**
 * Polls a build. The token must match the stored hash; mismatched or unknown
 * ids return null so the route can answer 404 without leaking existence.
 */
export async function getStatus(buildId: string, accessToken: string): Promise<BuildStatus | null> {
  const row = await prisma.apkBuild.findUnique({ where: { id: buildId } });
  if (!row || row.accessTokenHash !== hashAccessToken(accessToken)) return null;
  return toStatus(row as unknown as Record<string, unknown>);
}

/** Returns the on-disk APK path when the build is READY and the token matches. */
export async function resolveApkPath(buildId: string, accessToken: string): Promise<string | null> {
  const row = await prisma.apkBuild.findUnique({ where: { id: buildId } });
  if (!row || row.accessTokenHash !== hashAccessToken(accessToken)) return null;
  if (row.status !== 'READY' || !row.apkPath) return null;
  if (!existsSync(row.apkPath)) return null;
  return row.apkPath;
}

/** Deletes expired builds (rows + artifact directories). Called on each create. */
export async function cleanupExpired(): Promise<number> {
  const now = new Date();
  const expired = await prisma.apkBuild.findMany({ where: { expiresAt: { lt: now } } });
  let removed = 0;
  for (const row of expired) {
    if (row.storageDir) {
      await rm(path.resolve(row.storageDir), { recursive: true, force: true }).catch(() => undefined);
    }
    await prisma.apkBuild.delete({ where: { id: row.id } }).catch(() => undefined);
    removed += 1;
  }
  if (removed > 0) {
    logger.info({ removed }, 'Cleaned up expired APK builds');
  }
  return removed;
}

/** Count of in-flight builds (ops/health helper). */
export async function pendingCount(): Promise<number> {
  return prisma.apkBuild.count({ where: { status: { in: [...IDLE_STATUSES] } } });
}
