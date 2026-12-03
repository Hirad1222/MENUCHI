import { config } from '../../config/env';

/**
 * Plan catalog — the single source of truth for the plans MENUCHI offers.
 * PRO_MONTHLY price comes from SUBSCRIPTION_MONTHLY_PRICE_IRR and its period
 * is 30 days (matching PRO_PERIOD_DAYS in lib/period.ts and the webhook
 * renewal logic in payments.service.ts).
 */
export const PLAN_CATALOG = {
  FREE: {
    name: 'FREE',
    priceIrr: 0,
    durationDays: null,
    description: 'Menus are managed in the app; publishing and PRO features are disabled.',
  },
  PRO_MONTHLY: {
    name: 'PRO_MONTHLY',
    priceIrr: config.monthlyPriceIrr,
    durationDays: 30,
    description: 'Publish menus, custom domains, analytics and QR codes for 30 days.',
  },
} as const;

export type PlanName = keyof typeof PLAN_CATALOG;
