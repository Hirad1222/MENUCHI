import { defineConfig } from 'vitest/config';

/**
 * Unit tests run WITHOUT a database: src/lib/prisma is mocked with an
 * in-memory fake (see tests/helpers/fake-prisma.ts). The env values here are
 * required because src/config/env.ts validates the environment at import
 * time; they are test-only values and are never used by real services.
 */
export default defineConfig({
  test: {
    environment: 'node',
    include: ['tests/**/*.test.ts'],
    testTimeout: 20000,
    env: {
      NODE_ENV: 'test',
      PORT: '4000',
      DATABASE_URL: 'postgresql://menuchi:menuchi@localhost:5432/menuchi_test?schema=public',
      JWT_SECRET: 'test-only-jwt-secret-0123456789abcdef',
      CORS_ORIGINS: 'http://localhost:3000',
      PUBLIC_BASE_URL: 'http://localhost:4000',
      PUBLIC_MENU_BASE_DOMAIN: 'menus.example.com',
      PAYMENTS_WEBHOOK_SECRET: 'test-only-webhook-secret',
      SUBSCRIPTION_MONTHLY_PRICE_IRR: '1490000',
      ZARINPAL_MERCHANT_ID: '',
      PAYMENTS_SANDBOX: 'true',
      ADMIN_EMAIL: '',
      ADMIN_INITIAL_PASSWORD: '',
    },
  },
});
