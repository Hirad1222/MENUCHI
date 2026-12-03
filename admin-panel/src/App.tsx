import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { AuthProvider, useAuth } from './auth/AuthContext';
import Layout from './components/Layout';
import LoginPage from './pages/LoginPage';
import DashboardPage from './pages/DashboardPage';
import UsersPage from './pages/UsersPage';
import MenusPage from './pages/MenusPage';
import PaymentsPage from './pages/PaymentsPage';
import DomainsPage from './pages/DomainsPage';
import AuditLogsPage from './pages/AuditLogsPage';

// Route guard: while the stored token (if any) is being resolved through
// GET /api/me a splash is shown; without a token the user is redirected to
// /login, keeping the originally requested path for after sign-in.
function RequireAuth() {
  const { token, initializing } = useAuth();
  const location = useLocation();

  if (initializing) {
    return (
      <div className="route-loading" role="status">
        <span className="spinner" aria-hidden="true" />
        <span>Restoring session…</span>
      </div>
    );
  }

  if (!token) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  return <Layout />;
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route element={<RequireAuth />}>
            <Route path="/" element={<DashboardPage />} />
            <Route path="/users" element={<UsersPage />} />
            <Route path="/menus" element={<MenusPage />} />
            <Route path="/payments" element={<PaymentsPage />} />
            <Route path="/domains" element={<DomainsPage />} />
            <Route path="/audit-logs" element={<AuditLogsPage />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </AuthProvider>
    </BrowserRouter>
  );
}
