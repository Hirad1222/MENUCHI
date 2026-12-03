import type { ReactNode } from 'react';

// Generic table renderer used by every list page.
//
// - `rows === null`  -> loading row
// - `error` set      -> error row with optional retry
// - `rows.length===0`-> empty-state row
// - otherwise        -> one <tr> per row; cells use `render` when provided,
//                       otherwise the raw value of `row[column.key]`.

export interface Column<T> {
  key: string;
  header: string;
  render?: (row: T) => ReactNode;
  className?: string;
}

interface DataTableProps<T> {
  columns: Column<T>[];
  rows: T[] | null;
  rowKey: (row: T, index: number) => string;
  loading?: boolean;
  error?: string | null;
  emptyMessage?: string;
  onRetry?: () => void;
}

function rawValue<T>(row: T, key: string): ReactNode {
  const value = (row as Record<string, unknown>)[key];
  if (value === null || value === undefined || value === '') return '—';
  if (typeof value === 'boolean') return value ? 'Yes' : 'No';
  return String(value);
}

export default function DataTable<T>({
  columns,
  rows,
  rowKey,
  loading = false,
  error = null,
  emptyMessage = 'Nothing to show yet.',
  onRetry,
}: DataTableProps<T>) {
  const colSpan = columns.length;

  return (
    <div className="table-wrap">
      <table className="data-table">
        <thead>
          <tr>
            {columns.map((col) => (
              <th key={col.key} className={col.className} scope="col">
                {col.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {error ? (
            <tr className="state-row">
              <td colSpan={colSpan}>
                <div className="error-banner" role="alert">
                  <span>{error}</span>
                  {onRetry ? (
                    <button type="button" className="btn ghost" onClick={onRetry}>
                      Retry
                    </button>
                  ) : null}
                </div>
              </td>
            </tr>
          ) : loading || rows === null ? (
            <tr className="state-row" aria-busy="true">
              <td colSpan={colSpan}>
                <div className="inline-loading">
                  <span className="spinner" aria-hidden="true" />
                  <span>Loading…</span>
                </div>
              </td>
            </tr>
          ) : rows.length === 0 ? (
            <tr className="state-row">
              <td colSpan={colSpan}>
                <div className="empty-state">{emptyMessage}</div>
              </td>
            </tr>
          ) : (
            rows.map((row, index) => (
              <tr key={rowKey(row, index)}>
                {columns.map((col) => (
                  <td key={col.key} className={col.className}>
                    {col.render ? col.render(row) : rawValue(row, col.key)}
                  </td>
                ))}
              </tr>
            ))
          )}
        </tbody>
      </table>
    </div>
  );
}
