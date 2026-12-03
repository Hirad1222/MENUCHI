-- APK builder: anonymous menu-to-APK builds (free for FREE and PRO users).
-- Hand-written to mirror the ApkBuild model in prisma/schema.prisma.

CREATE TYPE "ApkBuildStatus" AS ENUM ('QUEUED', 'RUNNING', 'READY', 'FAILED');

-- CreateTable
CREATE TABLE "ApkBuild" (
    "id" TEXT NOT NULL,
    "status" "ApkBuildStatus" NOT NULL DEFAULT 'QUEUED',
    "stage" TEXT NOT NULL DEFAULT 'queued',
    "progress" INTEGER NOT NULL DEFAULT 0,
    "error" TEXT,
    "appName" TEXT NOT NULL,
    "applicationId" TEXT NOT NULL,
    "accessTokenHash" TEXT NOT NULL,
    "storageDir" TEXT,
    "apkPath" TEXT,
    "apkSizeBytes" INTEGER,
    "clientIp" TEXT,
    "expiresAt" TIMESTAMP(3) NOT NULL,
    "completedAt" TIMESTAMP(3),
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "ApkBuild_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE INDEX "ApkBuild_expiresAt_idx" ON "ApkBuild"("expiresAt");

-- CreateIndex
CREATE INDEX "ApkBuild_status_idx" ON "ApkBuild"("status");
