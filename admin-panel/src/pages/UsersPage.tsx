import { useState } from 'react';
import { apiFetch, errorMessage, formatDateTime } from '../api/client';
import { usePagedList } from '../hooks/usePagedList';
import DataTable from '../components/DataTable';
import type { Column } from '../components/DataTable';
import Pagination from '../components/Pagination';
import StatusBadge from '../components/StatusBadge';
import { useAuth } from '../auth/AuthContext';
import type { AdminUserRow } from '../types';

// GET /api/admin/users?page=&limit= — paginated user directory.
// Role management (PATCH /api/admin/users/:id/role) is exposed ONLY when the
// signed-in user has the SUPERADMIN role (GET /api/me provides the role);
// the backend enforces the same rule, the select is a UI convenience.

const ROLE_OPTIONS = ['USER', 'ADMIN', 'SUPERADMIN'];

export default function UsersPage() {
  const { user: me } = useAuth();
  const { page, goToPage, items, total, loading, error, refresh, limit } =
    usePagedList<AdminUserRow>('/api/admin/users');

  const [busyId, setBusyId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const canManageRoles = me?.role === 'SUPERADMIN';

  const changeRole = async (row: AdminUserRow, role: string) => {
    if (busyId) return;
    setBusyId(row.id);
    setActionError(null);
    try {
      await apiFetch(`/api/admin/users/${encodeURIComponent(row.id)}/role`, {
        method: 'PATCH',
        body: { role },
      });
      refresh();
    } catch (err) {
      setActionError(errorMessage(err));
    } finally {
      setBusyId(null);
    }
  };

  const columns: Column<AdminUserRow>[] = [
    {
      key: 'email',
      header: 'User',
      render: (row) => (
        <div className="cell-stack">
          <span className="cell-primary">{row.name && row.name.trim() !== '' ? row.name : '—'}</span>
          <span className="cell-secondary">{row.email ?? '—'}</span>
        </div>
      ),
    },
    {
      key: 'role',
      header: 'Role',
      render: (row) =>
        canManageRoles && row.id !== me?.id ? (
          <select
            className="role-select"
            value={row.role && ROLE_OPTIONS.includes(row.role) ? row.role : 'USER'}
            disabled={busyId === row.id}
            aria-label={`Role for ${row.email ?? row.id}`}
            onChange={(e) => void changeRole(row, e.target.value)}
          >
            {ROLE_OPTIONS.map((role) => (
              <option key={role} value={role}>
                {role}
              </option>
            ))}
          </select>
        ) : (
          <StatusBadge status={row.role ?? undefined} />
        ),
    },
    { key: 'createdAt', header: 'Created', render: (row) => formatDateTime(row.createdAt) },
  ];

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Users</h1>
          <p className="page-subtitle">
            Accounts registered on this instance, newest first.
            {!canManageRoles ? ' Role changes require SUPERADMIN.' : ''}
          </p>
        </div>
      </header>

      {actionError ? (
        <div className="error-banner" role="alert">
          <span>{actionError}</span>
          <button type="button" className="btn ghost" onClick={() => setActionError(null)}>
            Dismiss
          </button>
        </div>
      ) : null}

      <DataTable
        columns={columns}
        rows={items}
        rowKey={(row) => row.id}
        loading={loading}
        error={error}
        onRetry={refresh}
        emptyMessage="No users found."
      />

      <Pagination page={page} limit={limit} total={total} onPageChange={goToPage} />
    </section>
  );
}
