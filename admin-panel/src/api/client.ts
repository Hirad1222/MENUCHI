// Typed fetch wrapper for the MENUCHI admin panel.
//
// Contract notes (see docs/API.md):
// - Authenticated requests send `Authorization: Bearer <token>`; the JWT is
//   stored in localStorage under `menuchi_admin_token`.
// - Every error response has the shape `{ error: string, code?: string, details? }`.
// - 401 responses clear the stored token so the next render redirects to /login.

export const TOKEN_STORAGE_KEY = 'menuchi_admin_token';

const RAW_BASE_URL = import.meta.env.VITE_API_BASE_URL;

export const API_BASE_URL: string =
  typeof RAW_BASE_URL === 'string' && RAW_BASE_URL.trim() !== ''
    ? RAW_BASE_URL.trim().replace(/\/+$/, '')
    : 'http://localhost:4000';

export class ApiError extends Error {
  readonly status: number;
  readonly code?: string;
  readonly details?: unknown;

  constructor(message: string, status: number, code?: string, details?: unknown) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

export function errorMessage(err: unknown): string {
  if (err instanceof ApiError) {
    return err.status === 0
      ? 'Cannot reach the API. Check that the MENUCHI backend is running.'
      : err.message;
  }
  if (err instanceof Error && err.message) return err.message;
  return 'Unexpected error. Please try again.';
}

function readToken(): string | null {
  try {
    return window.localStorage.getItem(TOKEN_STORAGE_KEY);
  } catch {
    return null;
  }
}

export function getToken(): string | null {
  return readToken();
}

export function setToken(token: string): void {
  try {
    window.localStorage.setItem(TOKEN_STORAGE_KEY, token);
  } catch {
    // Storage unavailable (private mode): session will not persist.
  }
}

export function clearToken(): void {
  try {
    window.localStorage.removeItem(TOKEN_STORAGE_KEY);
  } catch {
    // Nothing to do.
  }
}

export interface QueryValue {
  [key: string]: string | number | boolean | undefined | null;
}

function buildUrl(path: string, query?: QueryValue): string {
  const normalized = path.startsWith('/') ? path : `/${path}`;
  let url = `${API_BASE_URL}${normalized}`;
  if (query) {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query)) {
      if (value === undefined || value === null || value === '') continue;
      params.set(key, String(value));
    }
    const encoded = params.toString();
    if (encoded) url += `?${encoded}`;
  }
  return url;
}

export interface ApiFetchOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  body?: unknown;
  query?: QueryValue;
  signal?: AbortSignal;
}

export async function apiFetch<T>(path: string, opts: ApiFetchOptions = {}): Promise<T> {
  const { method = 'GET', body, query, signal } = opts;
  const headers: Record<string, string> = { Accept: 'application/json' };
  const token = readToken();
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';

  let response: Response;
  try {
    response = await fetch(buildUrl(path, query), {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    });
  } catch {
    throw new ApiError('Network error', 0, 'NETWORK_ERROR');
  }

  const raw = await response.text();
  let payload: unknown = null;
  if (raw) {
    try {
      payload = JSON.parse(raw);
    } catch {
      payload = raw;
    }
  }

  if (!response.ok) {
    const shape = (payload && typeof payload === 'object' ? payload : {}) as {
      error?: unknown;
      code?: unknown;
      details?: unknown;
    };
    const message =
      typeof shape.error === 'string' && shape.error.length > 0
        ? shape.error
        : `Request failed with status ${response.status}`;
    // An expired/invalid session clears the token; RequireAuth then bounces
    // the user to /login on the next navigation.
    if (response.status === 401) clearToken();
    throw new ApiError(
      message,
      response.status,
      typeof shape.code === 'string' ? shape.code : undefined,
      shape.details,
    );
  }

  return payload as T;
}

// --------------------------------------------------------------------------- //
// Auth helpers
// --------------------------------------------------------------------------- //

export interface AdminUser {
  id: string;
  email: string;
  name?: string | null;
  role?: string;
}

interface LoginResponse {
  token?: string;
  user?: AdminUser;
}

interface MeResponse {
  user?: AdminUser;
}

/** POST /api/auth/login -> { token, user }. Stores the JWT in localStorage. */
export async function login(email: string, password: string): Promise<AdminUser> {
  const res = await apiFetch<LoginResponse>('/api/auth/login', {
    method: 'POST',
    body: { email, password },
  });
  if (typeof res?.token !== 'string' || res.token === '') {
    throw new ApiError('Login succeeded but the server did not return a token.', 500, 'INVALID_RESPONSE');
  }
  setToken(res.token);
  return res.user ?? { id: '', email };
}

/** Clears the stored JWT. */
export function logout(): void {
  clearToken();
}

/** GET /api/me -> the current user (tolerates both `{user}` and a bare user object). */
export async function fetchCurrentUser(): Promise<AdminUser> {
  const res = await apiFetch<AdminUser | MeResponse>('/api/me');
  if (res && typeof res === 'object' && 'user' in res && res.user) {
    return res.user;
  }
  return res as AdminUser;
}

// --------------------------------------------------------------------------- //
// Pagination helper
//
// Admin list endpoints accept `page` (1-based) and `limit` (default 20) query
// parameters. The panel parses list responses defensively: it understands
// `{ items, total }`, `{ data, total }`, a bare JSON array, and falls back to
// the first array-valued property so a slightly different envelope never
// crashes the UI.
// --------------------------------------------------------------------------- //

export interface PagedResult<T> {
  items: T[];
  total: number | null;
}

export function extractPage<T>(payload: unknown): PagedResult<T> {
  if (Array.isArray(payload)) {
    return { items: payload as T[], total: null };
  }
  if (payload && typeof payload === 'object') {
    const obj = payload as Record<string, unknown>;
    const totalCandidates = [obj.total, obj.count];
    const total = totalCandidates.find((v) => typeof v === 'number' && v >= 0);
    if (Array.isArray(obj.items)) {
      return { items: obj.items as T[], total: typeof total === 'number' ? total : null };
    }
    if (Array.isArray(obj.data)) {
      return { items: obj.data as T[], total: typeof total === 'number' ? total : null };
    }
    for (const value of Object.values(obj)) {
      if (Array.isArray(value)) {
        return { items: value as T[], total: typeof total === 'number' ? total : null };
      }
    }
  }
  return { items: [], total: null };
}

export function formatDateTime(value: number | string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '—';
  const date = typeof value === 'number' ? new Date(value) : new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return new Intl.DateTimeFormat('en-GB', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

export function formatAmount(amount: number | string | null | undefined, currency?: string | null): string {
  if (amount === null || amount === undefined || amount === '') return '—';
  const num = typeof amount === 'number' ? amount : Number(amount);
  const value = Number.isFinite(num) ? new Intl.NumberFormat('en-US').format(num) : String(amount);
  return currency ? `${value} ${currency}` : value;
}

export function formatCount(value: number | null | undefined): string {
  return typeof value === 'number' && Number.isFinite(value)
    ? new Intl.NumberFormat('en-US').format(value)
    : '—';
}
