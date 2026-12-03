import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import {
  ApiError,
  clearToken,
  fetchCurrentUser,
  getToken,
  login as apiLogin,
  logout as apiLogout,
} from '../api/client';
import type { AdminUser } from '../api/client';

interface AuthContextValue {
  token: string | null;
  user: AdminUser | null;
  initializing: boolean;
  login: (email: string, password: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setTokenState] = useState<string | null>(() => getToken());
  const [user, setUser] = useState<AdminUser | null>(null);
  const [initializing, setInitializing] = useState<boolean>(() => getToken() !== null);

  // On mount, when a stored token exists, resolve it into a user via
  // GET /api/me. A 401 means the token expired or was revoked: the client
  // clears it and the user is redirected to /login by RequireAuth.
  useEffect(() => {
    if (!getToken()) {
      setInitializing(false);
      return;
    }
    let cancelled = false;
    fetchCurrentUser()
      .then((me) => {
        if (cancelled) return;
        setUser(me);
        setTokenState(getToken());
      })
      .catch((err) => {
        if (cancelled) return;
        if (err instanceof ApiError && err.status === 401) {
          clearToken();
          setTokenState(null);
          setUser(null);
        }
        // Network failures keep the stored token: the user can retry.
      })
      .finally(() => {
        if (!cancelled) setInitializing(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const login = useCallback(async (email: string, password: string) => {
    const me = await apiLogin(email, password);
    setUser(me);
    setTokenState(getToken());
  }, []);

  const logout = useCallback(() => {
    apiLogout();
    setUser(null);
    setTokenState(null);
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({ token, user, initializing, login, logout }),
    [token, user, initializing, login, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>');
  return ctx;
}
