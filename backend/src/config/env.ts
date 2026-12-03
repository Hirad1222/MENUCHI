import 'dotenv/config';
import { z } from 'zod';

/**
 * Environment configuration, parsed and validated with zod at boot.
 *
 * The server refuses to start on invalid configuration rather than silently
 * misbehaving. Two hard safety rules are enforced here:
 *  1. NODE_ENV=production and PAYMENTS_SANDBOX=true is an invalid combination
 *     (the sandbox gateway is a local test harness and must never run in prod).
 *  2. In production, well-known default secrets are rejected.
 */

const envSchema = z.object({
  DATABASE_URL: z
    .string({ required_error: 'DATABASE_URL is required — copy .env.example to .env' })
    .min(1, 'DATABASE_URL is required — copy .env.example to .env'),
  PORT: z.coerce.number().int().min(1).max(65535).default(4000),
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  JWT_SECRET: z.string().min(16).default('change-me-32-chars-min'),
  CORS_ORIGINS: z.string().default('http://localhost:3000'),
  PUBLIC_BASE_URL: z.string().default('http://localhost:4000'),
  PUBLIC_MENU_BASE_DOMAIN: z.string().default('menus.example.com'),
  PAYMENTS_WEBHOOK_SECRET: z.string().min(1).default('change-me'),
  SUBSCRIPTION_MONTHLY_PRICE_IRR: z.coerce.number().int().positive().default(1490000),
  ZARINPAL_MERCHANT_ID: z.string().default(''),
  PAYMENTS_SANDBOX: z
    .string()
    .refine((value) => value === 'true' || value === 'false', 'PAYMENTS_SANDBOX must be "true" or "false"')
    .default('true'),
  ADMIN_EMAIL: z.string().default(''),
  ADMIN_INITIAL_PASSWORD: z.string().default(''),
});

const parsed = envSchema.safeParse(process.env);

if (!parsed.success) {
  const details = parsed.error.issues
    .map((issue) => `  - ${issue.path.join('.') || '(root)'}: ${issue.message}`)
    .join('\n');
  // eslint-disable-next-line no-console
  console.error(`[env] Invalid environment configuration:\n${details}`);
  process.exit(1);
}

const raw = parsed.data;

const nodeEnv = raw.NODE_ENV;
const paymentsSandbox = raw.PAYMENTS_SANDBOX === 'true';

if (nodeEnv === 'production' && paymentsSandbox) {
  throw new Error(
    '[env] Refusing to boot: PAYMENTS_SANDBOX=true is not allowed when NODE_ENV=production. ' +
      'The sandbox gateway is a local test harness, not a real payment provider.',
  );
}

if (nodeEnv === 'production') {
  if (raw.JWT_SECRET === 'change-me-32-chars-min') {
    throw new Error('[env] Refusing to boot: JWT_SECRET is still the example default. Set a strong random value.');
  }
  if (raw.PAYMENTS_WEBHOOK_SECRET === 'change-me') {
    throw new Error('[env] Refusing to boot: PAYMENTS_WEBHOOK_SECRET is still the example default.');
  }
}

export const config = {
  databaseUrl: raw.DATABASE_URL,
  port: raw.PORT,
  nodeEnv,
  isProduction: nodeEnv === 'production',
  isTest: nodeEnv === 'test',
  jwtSecret: raw.JWT_SECRET,
  corsOrigins: raw.CORS_ORIGINS.split(',')
    .map((origin) => origin.trim())
    .filter((origin) => origin.length > 0),
  publicBaseUrl: raw.PUBLIC_BASE_URL.replace(/\/+$/, ''),
  publicMenuBaseDomain: raw.PUBLIC_MENU_BASE_DOMAIN.toLowerCase(),
  paymentsWebhookSecret: raw.PAYMENTS_WEBHOOK_SECRET,
  monthlyPriceIrr: raw.SUBSCRIPTION_MONTHLY_PRICE_IRR,
  zarinpalMerchantId: raw.ZARINPAL_MERCHANT_ID.trim(),
  paymentsSandbox,
  adminEmail: raw.ADMIN_EMAIL.trim().toLowerCase(),
  adminInitialPassword: raw.ADMIN_INITIAL_PASSWORD,
} as const;

export type AppConfig = typeof config;
