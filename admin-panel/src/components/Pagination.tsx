// Pagination controls for list pages.
// `total === null` means the backend did not report a total count; in that
// case only Prev/Next are shown without a page count.

interface PaginationProps {
  page: number;
  limit: number;
  total: number | null;
  onPageChange: (page: number) => void;
}

export default function Pagination({ page, limit, total, onPageChange }: PaginationProps) {
  const totalPages =
    total !== null && limit > 0 ? Math.max(1, Math.ceil(total / limit)) : null;
  const onFirst = page <= 1;
  const onLast = totalPages !== null ? page >= totalPages : false;

  return (
    <div className="pagination">
      <button
        type="button"
        className="btn ghost"
        disabled={onFirst}
        onClick={() => onPageChange(page - 1)}
      >
        ← Prev
      </button>
      <span className="pagination-info">
        {totalPages !== null
          ? `Page ${page} of ${totalPages} · ${total} total`
          : `Page ${page}`}
      </span>
      <button
        type="button"
        className="btn ghost"
        disabled={onLast || (total !== null && total <= page * limit)}
        onClick={() => onPageChange(page + 1)}
      >
        Next →
      </button>
    </div>
  );
}
