import { usePagedList } from '../hooks/usePagedList';
import DataTable from '../components/DataTable';
import type { Column } from '../components/DataTable';
import Pagination from '../components/Pagination';
import StatusBadge from '../components/StatusBadge';
import { formatCount, formatDateTime } from '../api/client';
import type { AdminMenuRow } from '../types';

// GET /api/admin/menus?page=&limit= — every menu on the instance with its
// owner, publish state and category/product counts. The same response feeds
// the Domains page (each menu row may carry a `domains` array).

function ownerLabel(row: AdminMenuRow): string {
  if (typeof row.owner === 'string' && row.owner.trim() !== '') return row.owner;
  if (row.owner && typeof row.owner === 'object') {
    const email = row.owner.email ?? row.owner.name;
    if (email && email.trim() !== '') return email;
  }
  if (row.ownerEmail && row.ownerEmail.trim() !== '') return row.ownerEmail;
  return '—';
}

function menuName(row: AdminMenuRow): string {
  if (row.name && row.name.trim() !== '') return row.name;
  if (row.title && row.title.trim() !== '') return row.title;
  return row.id;
}

function isPublished(row: AdminMenuRow): boolean | null {
  if (typeof row.published === 'boolean') return row.published;
  if (typeof row.isPublished === 'boolean') return row.isPublished;
  return null;
}

function countsLabel(row: AdminMenuRow): string {
  const categories = row.counts?.categories ?? row.categoriesCount;
  const products = row.counts?.products ?? row.productsCount;
  if (categories === undefined && products === undefined) return '—';
  return `${formatCount(categories ?? null)} categories · ${formatCount(products ?? null)} products`;
}

export default function MenusPage() {
  const { page, goToPage, items, total, loading, error, refresh, limit } =
    usePagedList<AdminMenuRow>('/api/admin/menus');

  const columns: Column<AdminMenuRow>[] = [
    {
      key: 'name',
      header: 'Menu',
      render: (row) => (
        <div className="cell-stack">
          <span className="cell-primary">{menuName(row)}</span>
          <span className="cell-secondary mono">{row.id}</span>
        </div>
      ),
    },
    { key: 'owner', header: 'Owner', render: ownerLabel },
    {
      key: 'published',
      header: 'Status',
      render: (row) => {
        const published = isPublished(row);
        return published === null ? (
          <span className="badge muted">—</span>
        ) : (
          <StatusBadge status={published ? 'published' : 'draft'} />
        );
      },
    },
    { key: 'counts', header: 'Contents', render: countsLabel },
    { key: 'createdAt', header: 'Created', render: (row) => formatDateTime(row.createdAt) },
  ];

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Menus</h1>
          <p className="page-subtitle">All menus, newest first. Publishing state is enforced server-side.</p>
        </div>
      </header>

      <DataTable
        columns={columns}
        rows={items}
        rowKey={(row) => row.id}
        loading={loading}
        error={error}
        onRetry={refresh}
        emptyMessage="No menus found."
      />

      <Pagination page={page} limit={limit} total={total} onPageChange={goToPage} />
    </section>
  );
}
