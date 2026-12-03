import { useCallback, useEffect, useState } from 'react';
import { apiFetch, errorMessage, formatCount } from '../api/client';
import type { AdminStats } from '../types';

// GET /api/admin/stats -> platform counters rendered as stat cards.
// Field names follow the API contract exactly; a missing field renders as 0
// rather than crashing the page.

interface StatCard {
  label: string;
  hint: string;
  value?: number;
}

export default function DashboardPage() {
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await apiFetch<AdminStats>('/api/admin/stats');
      setStats(data);
    } catch (err) {
      setError(errorMessage(err));
      setStats(null);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const cards: StatCard[] = [
    { label: 'Users', hint: 'Registered accounts', value: stats?.users },
    { label: 'Menus', hint: 'All menus on this instance', value: stats?.menus },
    { label: 'Published menus', hint: 'Currently live public menus', value: stats?.publishedMenus },
    { label: 'Verified domains', hint: 'Custom domains that passed DNS verification', value: stats?.domainsVerified },
    {
      label: 'Paid payments total (IRR)',
      hint: 'Sum of PAID payments in Iranian rials',
      value: stats?.paymentsPaidTotalIrr,
    },
    { label: 'Active subscriptions', hint: 'Subscriptions currently in ACTIVE state', value: stats?.subscriptionsActive },
  ];

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Dashboard</h1>
          <p className="page-subtitle">Platform statistics from <code>GET /api/admin/stats</code>.</p>
        </div>
        <button type="button" className="btn ghost" onClick={() => void load()} disabled={loading}>
          Refresh
        </button>
      </header>

      {error ? (
        <div className="error-banner" role="alert">
          <span>{error}</span>
          <button type="button" className="btn ghost" onClick={() => void load()}>
            Retry
          </button>
        </div>
      ) : null}

      {loading && !stats ? (
        <div className="stat-grid">
          {Array.from({ length: 6 }, (_, i) => (
            <div key={i} className="stat-card skeleton" aria-hidden="true" />
          ))}
        </div>
      ) : (
        <div className="stat-grid">
          {cards.map((card) => (
            <article key={card.label} className="stat-card">
              <span className="stat-value">{formatCount(card.value ?? 0)}</span>
              <span className="stat-label">{card.label}</span>
              <span className="stat-hint">{card.hint}</span>
            </article>
          ))}
        </div>
      )}
    </section>
  );
}
