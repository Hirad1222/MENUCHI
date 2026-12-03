import { Router, json, type Express, type Request, type Response } from 'express';
import rateLimit from 'express-rate-limit';
import { validate } from '../../middleware/validate';
import { badRequest, notFound } from '../../lib/errors';
import { asyncHandler } from '../../lib/asyncHandler';
import { config } from '../../config/env';
import { createApkBuildSchema } from './schema';
import { createBuild, getStatus, resolveApkPath } from './service';
import { builderConfigured } from './worker';

/**
 * APK builder routes (all anonymous and free — no account, no subscription):
 *
 *   POST /api/apk-builds                     create a build (12 MB JSON body)
 *   GET  /api/apk-builds/:id?token=...       poll status/progress
 *   GET  /api/apk-builds/:id/download?token= download the signed APK
 *
 * The build access token is created once by POST and required everywhere
 * afterwards, so only the creator can poll or download (user-data isolation).
 */

const STANDARD_OPTIONS = { standardHeaders: true, legacyHeaders: false } as const;

/** 10 build requests / hour / IP (Gradle builds are expensive). */
function makeApkBuildLimiter() {
  return rateLimit({
    windowMs: 60 * 60 * 1000,
    limit: 10,
    ...STANDARD_OPTIONS,
    message: { error: 'Too many APK build requests, please try again later', code: 'RATE_LIMITED' },
  });
}

function tokenFromRequest(req: Request): string {
  const header = req.header('X-Access-Token');
  if (header) return header.trim();
  const query = req.query.token;
  return typeof query === 'string' ? query.trim() : '';
}

function clientIpOf(req: Request): string | undefined {
  return typeof req.ip === 'string' ? req.ip : undefined;
}

export function createApkBuildRouter(options: { rateLimit?: boolean } = {}): Router {
  const router = Router();

  if (options.rateLimit !== false) {
    router.use(makeApkBuildLimiter());
  }

  router.post(
    '/apk-builds',
    validate(createApkBuildSchema, 'body'),
    asyncHandler(async (req: Request, res: Response) => {
      const body = req.body as ReturnType<typeof createApkBuildSchema.parse>;
      const created = await createBuild(body, clientIpOf(req));
      res.status(201).json({
        ...created,
        builderConfigured: builderConfigured(),
        pollUrl: `/api/apk-builds/${created.id}?token=${created.accessToken}`,
      });
    }),
  );

  router.get(
    '/apk-builds/:id',
    asyncHandler(async (req: Request, res: Response) => {
      const token = tokenFromRequest(req);
      if (!token) throw badRequest('Missing build access token');
      const status = await getStatus(req.params.id as string, token);
      if (!status) throw notFound('Build not found');
      res.json(status);
    }),
  );

  router.get(
    '/apk-builds/:id/download',
    asyncHandler(async (req: Request, res: Response) => {
      const token = tokenFromRequest(req);
      if (!token) throw badRequest('Missing build access token');
      const apkPath = await resolveApkPath(req.params.id as string, token);
      if (!apkPath) throw notFound('APK is not ready for this build');
      const downloadName = `${config.publicBaseUrl ? new URL(config.publicBaseUrl).hostname : 'server'}.apk`;
      void downloadName;
      res.download(apkPath, 'menu-app.apk');
    }),
  );

  return router;
}

/**
 * Convenience export so app.ts can mount the module and its bigger JSON body
 * limit in one call. Express body parsers skip requests that were already
 * parsed, so mounting a 12 MB parser for this path before the global 1 MB one
 * is safe and affects nothing else.
 */
/**
 * Route-level 12 MB JSON body parser. MUST be mounted BEFORE the global 1 MB
 * express.json (body-parser skips already-parsed requests, so this wins for
 * /api/apk-builds and the global parser keeps its 1 MB limit everywhere else).
 */
export function apkBuildsBodyParser() {
  return json({ limit: '12mb' });
}

export function mountApkBuildRoutes(app: Express, options: { rateLimit?: boolean } = {}): void {
  app.use('/api', createApkBuildRouter(options));
}
