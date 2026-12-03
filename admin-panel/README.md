# MENUCHI Admin Panel

Operator console for the MENUCHI publishing platform. React 18 + Vite 5 +
TypeScript + react-router-dom v6, plain hand-written CSS (brand green
`#0E7C4A`, dark-mode friendly). No UI framework. **No fake data anywhere** —
every screen renders real responses from the MENUCHI backend API
([docs/API.md](../docs/API.md)).

## Screens

| Route | Endpoint | Contents |
| --- | --- | --- |
| `/login` | `POST /api/auth/login` | JWT sign-in; errors are shown inline |
| `/` | `GET /api/admin/stats` | Stat cards: users, menus, published menus, verified domains, paid payments total (IRR), active subscriptions |
| `/users` | `GET /api/admin/users` | Paginated directory; role `select` appears **only** when the signed-in user has the SUPERADMIN role (`PATCH /api/admin/users/:id/role`) |
| `/menus` | `GET /api/admin/menus` | Name, owner, published state, category/product counts, created date |
| `/payments` | `GET /api/admin/payments` | Amount, currency, gateway, status, gateway reference, dates |
| `/domains` | `GET /api/admin/menus` | Custom domains derived from the `domains` array on menu rows; explanatory empty state when the field is absent |
| `/audit-logs` | `GET /api/admin/audit-logs` | Action, entity, actor, IP, timestamp |

Every list uses the contract pagination parameters (`page`, 1-based, and
`limit`, default 20) with loading, error (retryable) and empty states.

## Requirements

- Node.js 20 (any Node 18+ works)
- A running MENUCHI backend (default `http://localhost:4000`)

## Setup and development

```bash
cp .env.example .env    # point VITE_API_BASE_URL at your backend
npm install
npm run dev             # http://localhost:5173
```

`.env` variables:

| Variable | Default | Meaning |
| --- | --- | --- |
| `VITE_API_BASE_URL` | `http://localhost:4000` | Backend origin; every `/api/...` request is prefixed with it |

## Production build

```bash
npm run build      # tsc --noEmit && vite build -> dist/
npm run preview    # serve dist/ locally on http://localhost:4173
npm run typecheck  # tsc --noEmit
```

CI (`.github/workflows/admin-ci.yml`) runs `npm ci`, `npm run build` and
`npx tsc --noEmit` on every push/PR touching `admin-panel/**`.

## Docker

The repo-level compose file builds this directory
(`docker compose up -d --build`). The image is multi-stage:
`node:20-alpine` runs the build (pass `VITE_API_BASE_URL` as a build arg),
`nginx:alpine` serves `dist/` with:

- SPA history fallback (`try_files ... /index.html`)
- `location /api/ { proxy_pass http://backend:4000; }` so the panel works in
  the compose network without CORS setup.

## First admin login

The panel has **no self-registration**. Create the first SUPERADMIN with the
backend seed, then sign in here:

```bash
cd ../backend
# set ADMIN_EMAIL and ADMIN_INITIAL_PASSWORD in backend/.env
npx prisma db seed
```

The role gate for the Users-page role editor reads the role returned by
`GET /api/me`: only `SUPERADMIN` sees the role `select`.

## Security notes

- The JWT is stored in `localStorage` under `menuchi_admin_token` and sent as
  `Authorization: Bearer <token>` on every request. Any 401 clears the token
  and the next navigation redirects to `/login`.
- Authorization is enforced **server-side**. The panel only renders what the
  API returns; hiding UI elements is a convenience, never the security
  boundary.
- Serve the panel over HTTPS in production and never on shared machines.

## Project structure

```
src/
  api/client.ts        apiFetch<T>, ApiError, token storage, login/logout,
                       pagination response parsing, formatting helpers
  auth/AuthContext.tsx session context (token + user), /api/me restore on mount
  App.tsx              router + RequireAuth redirect (no token -> /login)
  components/          Layout (sidebar + logout), DataTable, StatusBadge, Pagination
  hooks/usePagedList.ts shared page/limit fetching with loading/error/empty
  pages/               LoginPage, DashboardPage, UsersPage, MenusPage,
                       PaymentsPage, DomainsPage, AuditLogsPage
  types.ts             tolerant row shapes for admin list responses
  styles.css           complete hand-written stylesheet (light + dark)
```
