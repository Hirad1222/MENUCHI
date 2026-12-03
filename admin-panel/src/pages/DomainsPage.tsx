import { useCallback, useEffect, useState } from 'react';
import { apiFetch, errorMessage, formatDateTime } from '../api/client';
import DataTable from '../components/DataTable';
import type { Column } from '../components/DataTable';
import StatusBadge from '../components/StatusBadge';
import type { AdminDomainRow, AdminMenuRow } from '../types';

// Custom-domain overview.
//
// The admin API contract is menu-scoped, so this page derives its table from
// GET /api/admin/menus?limit=100: every menu row MAY carry a `domains` array
// (Menu -> domains relation). If the backend response does not include the
// field, an explanatory empty state is shown instead of guessing — the panel
// never invents data.

interface DomainRowView extends AdminDomainRow {
  menuLabel: string;
}

interface FetchState {
  menus: AdminMenuRow[] | null;
  loading: boolean;
  error: string | null;
}

export default function DomainsPage() {
  const [state, setState] = useState<FetchState>({ menus: null, loading: true, error: null });

  const load = useCallback(async () => {
    setState({ menus: null, loading: true, error: null });
    try {
      const payload = await apiFetch<unknown>(`/api/admin/menus?page=1&limit=100`);
      let menus: AdminMenuRow[] = [];
      if (Array.isArray(payload)) {
        menus = payload as AdminMenuRow[];
      } else if (payload && typeof payload === 'object') {
        const obj = payload as Record<string, unknown>;
        const list = Array.isArray(obj.items) ? obj.items : Array.isArray(obj.data) ? obj.data : [];
        menus = list as AdminMenuRow[];
      }
      setState({ menus, loading: false, error: null });
    } catch (err) {
      setState({ menus: null, loading: false, error: errorMessage(err) });
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const menus = state.menus ?? [];
  const domainsIncluded = menus.some((menu) => 'domains' in menu);
  const rows: DomainRowView[] = menus.flatMap((menu) => {
    const list = Array.isArray(menu.domains) ? menu.domains : [];
    return list.map((domain) => ({
      ...domain,
      menuLabel:
        (menu.name && menu.name.trim() !== '' && menu.name) ||
        (menu.title && menu.title.trim() !== '' && menu.title) ||
        menu.id,
    }));
  });

  const columns: Column<DomainRowView>[] = [
    {
      key: 'hostname',
      header: 'Hostname',
      render: (row) => <span className="mono">{row.hostname ?? '—'}</span>,
    },
    {
      key: 'menuLabel',
      header: 'Menu',
      render: (row) => (
        <div className="cell-stack">
          <span className="cell-primary">{row.menuLabel}</span>
          {row.menuId ? <span className="cell-secondary mono">{row.menuId}</span> : null}
        </div>
      ),
    },
    {
      key: 'status',
      header: 'Status',
      render: (row) => {
        const status = row.status ?? row.ownershipStatus ?? (row.verified ? 'verified' : null);
        return <StatusBadge status={status} />;
      },
    },
    { key: 'createdAt', header: 'Created', render: (row) => formatDateTime(row.createdAt) },
  ];

  const emptyMessage = domainsIncluded
    ? 'No custom domains configured yet.'
    : 'The admin menus response did not include a `domains` array, so no domain data can be shown here.';

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Domains</h1>
          <p className="page-subtitle">
            Custom hostnames attached to menus, derived from the admin menus listing.
          </p>
        </div>
        <button type="button" className="btn ghost" onClick={() => void load()} disabled={state.loading}>
          Refresh
        </button>
      </header>

      {!state.loading && !state.error && !domainsIncluded ? (
        <div className="notice-banner">
          The backend did not include a <code>domains</code> field on menu rows in this response.
          Domain verification details remain available per menu via the API
          (<code>GET /api/domains/:id/status</code>).
        </div>
      ) : null}

      <DataTable
        columns={columns}
        rows={state.error ? null : rows}
        rowKey={(row, index) => row.id ?? `${row.hostname ?? 'domain'}-${index}`}
        loading={state.loading}
        error={state.error}
        onRetry={load}
        emptyMessage={emptyMessage}
      />
    </section>
  );
}
