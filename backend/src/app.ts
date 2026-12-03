import express, { type Express } from 'express';
import helmet from 'helmet';
import cors from 'cors';
import pinoHttp from 'pino-http';

import { config } from './config/env';
import { logger } from './lib/logger';
import { notFound, badRequest } from './lib/errors';
import { asyncHandler } from './lib/asyncHandler';
import { makeGlobalLimiter } from './middleware/rateLimit';
import { errorHandler } from './middleware/errorHandler';

import { createAuthRouter } from './modules/auth/auth.routes';
import { createBusinessesRouter } from './modules/businesses/businesses.routes';
import { createMenusRouter } from './modules/menus/menus.routes';
import { createCategoriesRouter } from './modules/categories/categories.routes';
import { createProductsRouter } from './modules/products/products.routes';
import { createDomainsRouter } from './modules/domains/domains.routes';
import { createSubscriptionsRouter } from './modules/subscriptions/subscriptions.routes';
import { createPaymentsRouter, sandboxPageHandler, paymentReturnHandler } from './modules/payments/payments.routes';
import { createAnalyticsRouter } from './modules/analytics/analytics.routes';
import { createAdminRouter } from './modules/admin/admin.routes';
import { createPublicApiRouter, publicHtmlHandler } from './modules/public/public.routes';
import { renderMenuNotFoundPage } from './modules/public/renderer';
import { createQrRouter } from './modules/qr/qr.routes';
import { mountApkBuildRoutes, apkBuildsBodyParser } from './modules/apkbuild/routes';

import { createNodeDnsResolvers, type TxtResolver, type CnameResolver } from './lib/dns';
import { defaultTlsChecker, type TlsChecker } from './lib/tls';

export interface BuildAppOptions {
  /** Disable the global rate limiter (used by the test suite). Default: on. */
  rateLimit?: boolean;
  /** DNS/TLS probes for the custom-domain system. Production defaults use real node:dns / node:tls. */
  txtResolver?: TxtResolver;
  cnameResolver?: CnameResolver;
  tlsChecker?: TlsChecker;
}

/**
 * Build the Express application. Middleware order is part of the API contract:
 *
 *   pino-http -> helmet -> cors -> (webhook RAW body) -> express.json
 *   -> global rate limit -> routes -> /api/health -> 404 fallbacks
 *   -> errorHandler (always last).
 */
export function buildApp(options: BuildAppOptions = {}): Express {
  const app = express();

  app.disable('x-powered-by');
  // One proxy hop (Caddy) is trusted for client IP / protocol detection.
  app.set('trust proxy', 1);

  // Request logging (skips the health probe to keep logs readable).
  app.use(
    pinoHttp({
      logger,
      autoLogging: { ignore: (req) => (req.url ?? '').startsWith('/api/health') },
    }),
  );

  // CSP is disabled because the backend serves its own standalone HTML pages
  // (public menus, sandbox harness) with inline styles/scripts by design; all
  // other helmet protections remain active.
  app.use(helmet({ contentSecurityPolicy: false }));

  // CORS allowlist from CORS_ORIGINS (no-origin clients such as curl or
  // same-origin requests are always allowed; unknown origins get no CORS
  // headers so browsers refuse to read the response).
  app.use(
    cors({
      origin: (origin, callback) => {
        if (!origin || config.corsOrigins.includes(origin)) {
          callback(null, true);
          return;
        }
        callback(null, false);
      },
    }),
  );

  // Payment webhook needs the EXACT raw bytes for HMAC verification — must be
  // mounted BEFORE express.json. All other routes get the JSON parser.
  app.use('/api/payments/webhook', express.raw({ type: 'application/json', limit: '256kb' }));
  // APK builds upload bundled menu HTML (up to ~12 MB) — registered BEFORE the
  // global JSON parser so its bigger limit wins on this path only.
  app.use('/api/apk-builds', apkBuildsBodyParser());
  app.use(express.json({ limit: '1mb' }));

  if (options.rateLimit !== false) {
    app.use(makeGlobalLimiter());
  }

  const dns = createNodeDnsResolvers();
  const domainsRouter = createDomainsRouter({
    txtResolver: options.txtResolver ?? dns,
    cnameResolver: options.cnameResolver ?? dns,
    tlsChecker: options.tlsChecker ?? defaultTlsChecker,
  });

  // ---------------- API routes (all under /api) ----------------
  app.use('/api', createAuthRouter()); // /auth/register, /auth/login, /me
  app.use('/api', createPublicApiRouter()); // /public/:slug (JSON)
  app.use('/api', createAnalyticsRouter()); // /public/:slug/events, /analytics/:menuId
  app.use('/api', createQrRouter()); // /qr
  app.use('/api/businesses', createBusinessesRouter());
  app.use('/api/menus', createMenusRouter());
  app.use('/api', createCategoriesRouter()); // /menus/:menuId/categories, /categories/:id
  app.use('/api', createProductsRouter()); // /menus/:menuId/products, /products/:id
  app.use('/api', domainsRouter); // /domains...
  app.use('/api/subscription', createSubscriptionsRouter());
  app.use('/api', createPaymentsRouter()); // /payments/webhook, /payments/:id/verify, /payments
  app.use('/api', createAdminRouter()); // /admin/...
  mountApkBuildRoutes(app, { rateLimit: options.rateLimit }); // /apk-builds

  // Health/readiness probe (public, unauthenticated).
  app.get('/api/health', (_req, res) => {
    res.json({ status: 'ok' });
  });

  // Unknown /api routes: JSON 404.
  app.use('/api', (_req, _res, next) => {
    next(notFound('Route not found'));
  });

  // ---------------- Public HTML pages ----------------
  app.get('/public/:slug', asyncHandler(publicHtmlHandler));
  app.get('/payments/sandbox.html', sandboxPageHandler);
  app.get('/payments/return', paymentReturnHandler);

  // Unknown non-API GET routes get the styled public 404 page; anything else
  // is a JSON 404.
  app.use((req, res, next) => {
    if (req.method === 'GET' && !req.path.startsWith('/api/')) {
      res.status(404).type('html').send(renderMenuNotFoundPage());
      return;
    }
    next(badRequest('Route not found'));
  });

  app.use(errorHandler);

  return app;
}
