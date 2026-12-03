/**
 * Pure subscription period/status helpers.
 *
 * These encode the MENUCHI PRO billing semantics:
 *  - PRO periods are 30 days.
 *  - A renewal extends from max(now, current period end) so early renewals do
 *    not lose paid time.
 *  - Status derived from the clock: ACTIVE while the period end is in the
 *    future, PAST_DUE during a 7-day grace window after the period end,
 *    EXPIRED afterwards.
 */

export const PRO_PERIOD_DAYS = 30;
export const GRACE_DAYS = 7;

const DAY_MS = 86_400_000;

export function addDays(date: Date, days: number): Date {
  return new Date(date.getTime() + days * DAY_MS);
}

/**
 * The period end for a renewal starting at `now`: extends from the current
 * period end when it is still in the future (stacking early renewals),
 * otherwise from now.
 */
export function extendPeriod(currentPeriodEnd: Date | null, now: Date, days = PRO_PERIOD_DAYS): Date {
  const base = currentPeriodEnd && currentPeriodEnd.getTime() > now.getTime() ? currentPeriodEnd : now;
  return addDays(base, days);
}

export type EffectiveStatus = 'ACTIVE' | 'PAST_DUE' | 'EXPIRED';

/**
 * Derive the effective status of a subscription at time `now`. The stored
 * status is the billing system's view (ACTIVE/CANCELED); this computes the
 * time-based view used for gating PRO features.
 */
export function subscriptionStatusAt(
  currentPeriodEnd: Date | string | null,
  now: Date,
  canceled = false,
): EffectiveStatus {
  if (canceled) return 'EXPIRED';
  if (!currentPeriodEnd) return 'ACTIVE';
  const end = new Date(currentPeriodEnd).getTime();
  const t = now.getTime();
  if (t <= end) return 'ACTIVE';
  if (t <= end + GRACE_DAYS * DAY_MS) return 'PAST_DUE';
  return 'EXPIRED';
}

export interface ProSubscriptionShape {
  plan: string;
  status: string;
  currentPeriodEnd: Date | string | null;
  cancelAtPeriodEnd?: boolean;
}

/**
 * Whether the given subscription currently grants PRO access: plan must be
 * PRO_MONTHLY, the stored status ACTIVE, and the period must not have lapsed
 * beyond the grace window.
 */
export function isProActive(sub: ProSubscriptionShape | null, now: Date): boolean {
  if (!sub) return false;
  if (sub.plan !== 'PRO_MONTHLY') return false;
  if (sub.status !== 'ACTIVE') return false;
  return subscriptionStatusAt(sub.currentPeriodEnd, now, sub.cancelAtPeriodEnd === true) === 'ACTIVE';
}
