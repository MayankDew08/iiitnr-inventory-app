# Ephemeral Demo Mode

Demo mode turns the backend into a disposable sandbox: every twelve hours it
truncates the business tables and reseeds a realistic baseline, and the client
shows a small countdown banner with one-tap role switching. It is **off by
default** and exists for public demos, portfolio links and evaluators who
should not need an IIITNR Google account.

> **Never enable demo mode on a database that holds real data.** A reset is a
> `TRUNCATE ... CASCADE` of every business table. Use a dedicated database and
> a dedicated `JWT_SECRET`.

## What gets created

When `DEMO_MODE=true` the backend additionally registers:

| Route | Purpose |
|---|---|
| `GET /demo/status` | Whether the seed exists, the reset schedule, the role list and the seeded approved-request ID |
| `POST /demo/login` | Body `{ "role": "STUDENT" \| "LA" \| "FACULTY" \| "ADMIN" \| "PENDING" }`; issues a normal `@fastify/jwt` token |
| `POST /demo/reset` | Only present when `DEMO_RESET_TOKEN` is set; requires `X-Demo-Reset-Token` |

When demo mode is off those routes return `404`, no demo data is seeded, and no
scheduler starts.

## Enabling it

Add these to `backend/.env` (or pass them to the container):

| Variable | Default | Notes |
|---|---|---|
| `DEMO_MODE` | off | `true` / `1` / `yes` enables the routes, seed and scheduler |
| `DEMO_RESET_INTERVAL_HOURS` | `12` | Any number from 1 to 720; invalid values fall back to 12 |
| `DEMO_RESET_TOKEN` | unset | When set, exposes `POST /demo/reset`. Letting it stay empty is the safest default |

Demo mode also forces outgoing mail off even if `MAIL_ENABLED=true`; a copied
production `.env` therefore cannot send real SMTP mail from a sandbox. The
backend logs that suppression once at boot.

The entrypoint runs `scripts/demo-seed.ts` on boot, which is **ensure-only**:
it seeds an empty database and refreshes an expired one, but restarting a
container does not wipe an in-progress demo. To force a reset from a shell:

```bash
cd backend
DEMO_MODE=true bun run scripts/demo-seed.ts --force
```

## Running the dedicated stack

`backend/compose.demo.yaml` starts a demo backend on port `4001` plus its own
PostgreSQL and named volumes. It does not touch the production Compose stack:

```bash
cd backend
podman compose -f compose.demo.yaml up --build -d
curl http://localhost:4001/demo/status
```

Configuration is supplied through environment variables (or a local
`backend/.env.demo` exported into the shell):

| Variable | Default |
|---|---|
| `DEMO_BACKEND_PORT` | `4001` |
| `DEMO_DB_USER` | `demo` |
| `DEMO_DB_PASSWORD` | **required**, no default (`openssl rand -hex 32`) |
| `DEMO_DB_NAME` | `iiitnr_inventory_demo` |
| `DEMO_JWT_SECRET` | **required**, no default; use a dedicated value (`openssl rand -hex 32`) |
| `DEMO_ALLOWED_ORIGINS` | `http://localhost:8080,http://127.0.0.1:8080` |
| `DEMO_RESET_INTERVAL_HOURS` | `12` |
| `DEMO_RESET_TOKEN` | unset (reset endpoint off) |

To stop it and delete the disposable data:

```bash
podman compose -f compose.demo.yaml down -v
```

## Demo accounts

The client hides Google sign-in when it detects `/demo/status` and shows one
card per role instead. The direct password for every account is `demo1234`.

| Role | Email | What to explore |
|---|---|---|
| `STUDENT` | `student@demo.iiitnr.invalid` | Catalog, cart, own requests, renewals, fines |
| `LA` | `la@demo.iiitnr.invalid` | Components and requests for `IoT_Lab` and `Robo_Lab`, issue/return |
| `FACULTY` | `faculty@demo.iiitnr.invalid` | Pending approvals and renewal decisions |
| `ADMIN` | `admin@demo.iiitnr.invalid` | Everything, including user management and the audit log |
| `PENDING` | `pending@demo.iiitnr.invalid` | The explanatory pending screen; protected APIs still return 403 |

Switching roles replaces the stored token and rebuilds the navigation graph,
so the bottom navigation, admin/LA-only rows, cached profile and screen
ViewModels are refreshed immediately. No browser reload or app restart is
needed.

The seeded approved request belongs to the demo LA's `IoT_Lab`. Open
**Requests**, use the request-ID/QR action, and press **Use demo request**; it
fills the ID and opens the request for review. This is the fallback path for
web and desktop, where a camera QR scan is not available. The same ID is
returned as `readyRequestId` by `/demo/status`.

## What the seed contains

- 15 components across the IoT, Robo and VLSI labs, including out-of-stock and
  low-stock examples.
- Requests that cover pending approval, approved/ready to issue, issued,
  overdue renewal, partially returned/consumed/lost, completed and rejected.
- Notifications for each demo account and audit-log entries for the important
  transitions.
- A `DemoState` row holding `lastResetAt`, `nextResetAt`, `seedVersion` and
  `resetCount`.

IDs are deterministic (`demo-request-...`, `demo-component-...`), so links and
the client's "Use demo request" shortcut survive a reset. The overdue sample is
a `REQUESTED_RENEW` rather than an active overdue loan, so the hourly sweeps do
not immediately rewrite it.

## Reset semantics

The scheduler reads `DemoState.nextResetAt` and runs a reset at that moment.
A reset:

1. Opens a transaction and truncates all business tables with `RESTART IDENTITY CASCADE`.
2. Inserts the deterministic seed for the current time.
3. Updates `DemoState` with the next window and increments `resetCount`.
4. After the transaction commits, deletes visitor-uploaded files under `uploads/` and `private-uploads/` (keeping `.gitkeep` and the directory tree). A missing directory is ignored and a cleanup failure is logged without failing the reset.

That makes the baseline reproducible and removes every visitor-created row.
The transaction serializes against in-flight requests, so a reset cannot leave
a half-seeded database. If a reset fails, the scheduler retries in an hour and
logs the error.

`POST /demo/reset` is protected only by `X-Demo-Reset-Token` (not by a user
role) so an operator can reset a shared demo without a JWT. It is rate-limited
when the route exists and returns `401` for a wrong token. It is not registered
when `DEMO_RESET_TOKEN` is empty.

## Pointing the WasmJs client at a hosted demo

The normal production build talks to `https://inventory.iiitnr.ac.in/api`.
The `apiBaseUrl` Gradle property overrides the API base for any client task,
which is the supported way to run the web client against a live demo backend.

Run the development web server against the demo API:

```bash
# The value is the exact API base, including /api if the proxy uses that prefix.
just web-api https://demo.example.com/api
```

Build a static production bundle instead:

```bash
just web-api-build https://demo.example.com/api

# Serve the bundle locally:
python3 -m http.server 8080 \
  --directory app/web/build/dist/wasmJs/productionExecutable
```

The same property works directly in Gradle:

```bash
cd app
./gradlew :web:wasmJsBrowserDevelopmentRun -PapiBaseUrl=https://demo.example.com/api
./gradlew :web:wasmJsBrowserDistribution \
  -Pkotlin.native.ignoreDisabledTargets=true \
  -PapiBaseUrl=https://demo.example.com/api
```

Checklist for a hosted demo:

- The URL must expose the same paths as the backend (`/demo/status`,
  `/auth/me`, `/components`, ...). If Caddy strips `/api`, pass
  `https://demo.example.com/api`; if the backend is served at the root, pass the
  root URL without a trailing slash.
- `DEMO_ALLOWED_ORIGINS` (compose) / `ALLOWED_ORIGINS` must include the hosted
  web origin that serves the WasmJs bundle (for example `https://demo.example.com`,
  or `http://localhost:8080` when testing locally), otherwise the browser's CORS
  preflight fails.
- Use a dedicated `JWT_SECRET` and a dedicated database for the demo host.
- Keep `DEMO_RESET_TOKEN` secret; do not put it in the web bundle.
- The web client keeps the token in memory and restores it after a reload from
  the `SameSite=Strict` session cookie. Host the WasmJs bundle and the API on the
  **same site** (for example behind Caddy or Nginx on one domain) if page
  reloads should keep the active demo role. On a separate origin the cookie is
  not sent, so a reload returns to the demo login screen. Desktop and mobile
  persist the demo token normally.

## Verification

```bash
cd backend
bun test tests/demo-mode.test.ts
```

The suite asserts that the routes are absent when demo mode is off, that every
role receives a valid JWT with the expected RBAC, that the demo LA can see the
seeded approved request, that demo roles cannot be stripped through
`/admin/users`, that reset restores the exact baseline, and that mail stays
suppressed while demo mode is on. It also checks that demo accounts and
previously issued demo JWTs are rejected with `401` once demo mode is off, and
that a reset removes uploaded files while preserving `.gitkeep` and directories.
