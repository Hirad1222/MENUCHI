import { usePagedList } from '../hooks/usePagedList';
import DataTable from '../components/DataTable';
import type { Column } from '../components/DataTable';
import Pagination from '../components/Pagination';
import { formatDateTime } from '../api/client';
import type { AuditLogRow } from '../types';

// GET /api/admin/audit-logs?page=&limit= — who did what, from where, when.
// Rows are written by the backend for every privileged action (role changes,
// publishing, domain operations, payments).

export default function AuditLogsPage() {
  const { page, goToPage, items, total, loading, error, refresh, limit } =
    usePagedList<AuditLogRow>('/api/admin/audit-logs');

  const columns: Column<AuditLogRow>[] = [
    {
      key: 'action',
      header: 'Action',
      render: (row) => <span className="code-chip">{row.action ?? '—'}</span>,
    },
    {
      key: 'entityType',
      header: 'Entity',
      render: (row) => {
        const type = row.entityType ?? row.entity;
        const label = type && type.trim() !== '' ? type : '—';
        return (
          <div className="cell-stack">
            <span className="cell-primary">{label}</span>
            {row.entityId ? <span className="cell-secondary mono">{row.entityId}</span> : null}
          </div>
        );
      },
    },
    {
      key: 'actor',
      header: 'Actor',
      render: (row) => {
        const actor = row.actor ?? row.actorId;
        return actor && actor.trim() !== '' ? actor : 'system';
      },
    },
    {
      key: 'ip',
      header: 'IP',
      render: (row) => (row.ip && row.ip.trim() !== '' ? <span className="mono">{row.ip}</span> : '—'),
    },
    { key: 'createdAt', header: 'When', render: (row) => formatDateTime(row.createdAt) },
  ];

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Audit logs</h1>
          <p className="page-subtitle">Every privileged mutation recorded by the backend, newest first.</p>
        </div>
      </header>

      <DataTable
        columns={columns}
        rows={items}
        rowKey={(row, index) => row.id ?? `log-${index}`}
        loading={loading}
        error={error}
        onRetry={refresh}
        emptyMessage="No audit entries recorded yet."
      />

      <Pagination page={page} limit={limit} total={total} onPageChange={goToPage} />
    </section>
  );
}
