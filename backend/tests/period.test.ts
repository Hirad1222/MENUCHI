import { describe, it, expect } from 'vitest';
import { addDays, extendPeriod, subscriptionStatusAt, isProActive, PRO_PERIOD_DAYS, GRACE_DAYS } from '../src/lib/period';

const DAY_MS = 86_400_000;

describe('period helpers (pure, no database)', () => {
  it('addDays adds exactly N days', () => {
    const base = new Date('2025-06-01T00:00:00.000Z');
    expect(addDays(base, 30).toISOString()).toBe('2025-07-01T00:00:00.000Z');
    expect(addDays(base, 0)).toEqual(base);
    expect(addDays(base, -7).toISOString()).toBe('2025-05-25T00:00:00.000Z');
    expect(PRO_PERIOD_DAYS).toBe(30);
    expect(GRACE_DAYS).toBe(7);
  });

  it('extendPeriod stacks early renewals on top of the current period end', () => {
    const now = new Date('2025-06-15T00:00:00.000Z');
    const futureEnd = new Date('2025-06-20T00:00:00.000Z');

    // Renewal before expiry: extends from the existing period end (no lost time).
    expect(extendPeriod(futureEnd, now).toISOString()).toBe('2025-07-20T00:00:00.000Z');

    // Lapsed subscription: starts fresh from now.
    const pastEnd = new Date('2025-06-01T00:00:00.000Z');
    expect(extendPeriod(pastEnd, now).toISOString()).toBe('2025-07-15T00:00:00.000Z');

    // No previous period (first purchase): 30 days from now.
    expect(extendPeriod(null, now).toISOString()).toBe('2025-07-15T00:00:00.000Z');
  });

  it('derives ACTIVE while the period end is in the future', () => {
    const now = new Date('2025-06-10T00:00:00.000Z');
    expect(subscriptionStatusAt(new Date('2025-06-11T00:00:00.000Z'), now)).toBe('ACTIVE');
    expect(subscriptionStatusAt(new Date('2025-06-10T00:00:00.000Z'), now)).toBe('ACTIVE'); // exact boundary
    expect(subscriptionStatusAt(null, now)).toBe('ACTIVE');
  });

  it('derives PAST_DUE during the 7-day grace window after the period end', () => {
    const now = new Date('2025-06-10T00:00:00.000Z');
    expect(subscriptionStatusAt(new Date('2025-06-09T23:59:59.000Z'), now)).toBe('PAST_DUE');
    expect(subscriptionStatusAt(new Date('2025-06-03T00:00:00.000Z'), now)).toBe('PAST_DUE'); // exactly 7d
  });

  it('derives EXPIRED after the grace window or when canceled', () => {
    const now = new Date('2025-06-10T00:00:00.000Z');
    expect(subscriptionStatusAt(new Date('2025-06-02T00:00:01.000Z'), now)).toBe('EXPIRED'); // > 7d
    expect(subscriptionStatusAt(new Date('2026-01-01T00:00:00.000Z'), now, true)).toBe('EXPIRED'); // canceled
  });

  it('isProActive grants PRO only for ACTIVE PRO_MONTHLY periods', () => {
    const now = new Date('2025-06-10T00:00:00.000Z');
    const pro = { plan: 'PRO_MONTHLY', status: 'ACTIVE', currentPeriodEnd: new Date('2025-06-20T00:00:00.000Z') };
    expect(isProActive(pro, now)).toBe(true);

    expect(isProActive({ ...pro, plan: 'FREE' }, now)).toBe(false);
    expect(isProActive({ ...pro, status: 'PAST_DUE' }, now)).toBe(false);
    expect(isProActive({ ...pro, currentPeriodEnd: new Date('2025-06-01T00:00:00.000Z') }, now)).toBe(false);
    expect(isProActive({ ...pro, currentPeriodEnd: new Date('2025-06-11T00:00:00.000Z'), cancelAtPeriodEnd: true }, now)).toBe(false);
    expect(isProActive(null, now)).toBe(false);
  });
});
