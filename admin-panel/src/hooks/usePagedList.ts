import { useCallback, useEffect, useState } from 'react';
import { apiFetch, extractPage } from '../api/client';

// Shared pagination state for admin list pages.
//
// Endpoints follow the API contract: `page` is 1-based and `limit` defaults
// to 20. The hook appends both to the given path, tracks the current page and
// exposes refresh() after mutations (e.g. a role change).

export function usePagedList<T>(path: string, limit = 20) {
  const [page, setPage] = useState(1);
  const [items, setItems] = useState<T[] | null>(null);
  const [total, setTotal] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);

  const refresh = useCallback(() => setTick((t) => t + 1), []);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    const separator = path.includes('?') ? '&' : '?';
    apiFetch<unknown>(`${path}${separator}page=${page}&limit=${limit}`)
      .then((payload) => {
        if (!active) return;
        const parsed = extractPage<T>(payload);
        setItems(parsed.items);
        setTotal(parsed.total);
      })
      .catch((err) => {
        if (!active) return;
        setError(err instanceof Error ? err.message : 'Request failed');
        setItems([]);
        setTotal(null);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [path, page, limit, tick]);

  const goToPage = useCallback((next: number) => {
    setPage(Math.max(1, next));
    window.scrollTo({ top: 0 });
  }, []);

  return { page, goToPage, items, total, loading, error, refresh, limit };
}
