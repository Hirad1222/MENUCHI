import { usePagedList } from '../hooks/usePagedList';
import DataTable from '../components/DataTable';
import type { Column } from '../components/DataTable';
import Pagination from '../components/Pagination';
import StatusBadge from '../components/StatusBadge';
import { formatAmount, formatDateTime } from '../api/client';
import type { AdminPaymentRow } from '../types';

// GET /api/admin/payments?page=&limit= — payment ledger with gateway refs.
// Status values follow the payment lifecycle: PENDING / PAID / FAILED.

export default function PaymentsPage() {
  const { page, goToPage, items, total, loading, error, refresh, limit } =
    usePagedList<AdminPaymentRow>('/api/admin/payments');

  const columns: Column<AdminPaymentRow>[] = [
    {
      key: 'amount',
      header: 'Amount',
      render: (row) => <span className="mono">{formatAmount(row.amount, row.currency)}</span>,
    },
    {
      key: 'gateway',
      header: 'Gateway',
      render: (row) => {
        const gateway = row.gateway ?? row.provider;
        return gateway && gateway.trim() !== '' ? gateway : '—';
      },
    },
    { key: 'status', header: 'Status', render: (row) => <StatusBadge status={row.status ?? undefined} /> },
    {
      key: 'gatewayRef',
      header: 'Gateway reference',
      render: (row) => {
        const ref = row.gatewayRef ?? row.providerRef;
        return ref && ref.trim() !== '' ? <span className="mono">{ref}</span> : '—';
      },
    },
    { key: 'createdAt', header: 'Created', render: (row) => formatDateTime(row.createdAt) },
    { key: 'paidAt', header: 'Paid', render: (row) => formatDateTime(row.paidAt) },
  ];

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Payments</h1>
          <p className="page-subtitle">Subscription payment records, newest first.</p>
        </div>
      </header>

      <DataTable
        columns={columns}
        rows={items}
        rowKey={(row) => row.id}
        loading={loading}
        error={error}
        onRetry={refresh}
        emptyMessage="No payments recorded yet."
      />

      <Pagination page={page} limit={limit} total={total} onPageChange={goToPage} />
    </section>
  );
}
