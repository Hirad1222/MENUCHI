import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

// Application chrome: sidebar navigation and logout.
// Responsive: below 900px the sidebar slides in over a backdrop, toggled by
// the hamburger in the mobile bar (CSS-only via a hidden checkbox).

const NAV_ITEMS = [
  { to: '/', label: 'Dashboard', end: true },
  { to: '/users', label: 'Users', end: false },
  { to: '/menus', label: 'Menus', end: false },
  { to: '/payments', label: 'Payments', end: false },
  { to: '/domains', label: 'Domains', end: false },
  { to: '/audit-logs', label: 'Audit logs', end: false },
];

export default function Layout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate('/login', { replace: true });
  };

  return (
    <div className="app-shell">
      <input type="checkbox" id="nav-toggle" className="nav-toggle" aria-hidden="true" />
      <aside className="sidebar">
        <div className="sidebar-brand">
          <span className="brand-mark">M</span>
          <span className="brand-text">
            MENUCHI
            <small>Admin panel</small>
          </span>
        </div>
        <nav className="sidebar-nav" aria-label="Main navigation">
          {NAV_ITEMS.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={({ isActive }) => `nav-link${isActive ? ' active' : ''}`}
            >
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-footer">
          {user ? (
            <div className="session-box">
              <span className="session-email" title={user.email}>
                {user.name && user.name.trim() !== '' ? user.name : user.email}
              </span>
              {user.role ? <span className="session-role">{user.role}</span> : null}
            </div>
          ) : null}
          <button type="button" className="btn ghost block" onClick={handleLogout}>
            Log out
          </button>
        </div>
      </aside>
      <label htmlFor="nav-toggle" className="sidebar-backdrop" aria-hidden="true" />
      <div className="app-main">
        <header className="mobile-bar">
          <label htmlFor="nav-toggle" className="hamburger" aria-label="Toggle navigation">
            <span />
            <span />
            <span />
          </label>
          <span className="mobile-title">MENUCHI Admin</span>
        </header>
        <main className="app-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
