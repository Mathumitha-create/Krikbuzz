# Krikbuzz Live

Every Ball. Every Moment. Live.

A mobile-first cricket match centre with a Java 21 backend and React frontend. A continuously running T20 simulator is the only simulated data source. Users, deliveries, predictions, points, chat and background jobs use a persistent database.

**Delivery status:** the app is implemented and runs locally. Backend, frontend, browser, API and concurrent WebSocket checks have executed. Real Gemini calls, real push delivery, Docker execution and deployment are not verified. Missing Gemini credentials intentionally prevent ordinary chat from bypassing AI moderation. See [verification](docs/VERIFICATION.md) and [limitations](#known-limitations).

## What it solves

Fans need an immediate scoreboard, reliable recovery after a dropped connection, useful statistical answers and fair server-enforced predictions. Krikbuzz combines those features around one authoritative, transactionally updated match stream rather than treating each browser as a separate simulation.

## Features

- [x] Signup/login; normalized unique emails; BCrypt; expiring, signed JWTs; FAN/ADMIN authorization.
- [x] Public live scorecards and `demo` India–Australia T20 simulation.
- [x] Dot balls, 1/2/3/4/6 runs, wides, no-balls, byes, leg-byes, bowled dismissals and free hits.
- [x] Persistent monotonic sequences across innings, cycles and restarts.
- [x] Native JSON WebSockets, bounded outbound queues, heartbeat, ordered replay and gap recovery.
- [x] Atomic upcoming-over prediction locking, uniqueness, settlement and real leaderboard.
- [x] Persistent chat, deterministic abuse checks, Gemini moderation integration, Redis sliding-window limits.
- [x] Bounded asynchronous Gemini commentary workers, retries, explicit fallback labels.
- [x] Grounded Ask the Match, verified snapshots and unsupported-question refusal.
- [x] Asynchronous three-highlight innings summaries, stored and broadcast.
- [x] Shared PostgreSQL simulator lease, Redis Pub/Sub and durable outbox reconciliation.
- [x] Dark/light responsive UI, scorecard tables, persisted-data charts, mobile tabs and reduced motion.
- [x] Installable PWA shell and IndexedDB score/sequence/history snapshots.
- [x] Browser voice recognition where available, reviewable typed questions and text-to-speech.
- [x] Optional persistent VAPID wicket subscriptions and notification service worker.
- [x] Protected operational metrics, safe manual delivery and failed-commentary retry.
- [x] Docker/Compose, two-instance proxy profile, OpenAPI, Swagger UI and Postman collection.
- [ ] Real Gemini evaluation: requires API key/model and an external smoke run.
- [ ] Real push delivery: requires VAPID keys, permission and a supported secure browser.
- [ ] Docker/Testcontainers execution: Docker is unavailable in the development environment.
- [ ] Production deployment and long-duration capacity certification.

The checked AI/push entries describe implemented integrations, not verified external delivery.

## Stack

React, Vite, TypeScript, Tailwind CSS, React Router, TanStack Query, Zustand, Axios, native WebSocket, Framer Motion, Lucide, Recharts and IndexedDB. Java 21, Spring Boot 3.5, Maven, Spring Security, JPA, JDBC, Flyway, PostgreSQL and Redis. Tests use JUnit, Mockito, Testcontainers, Vitest, React Testing Library, Playwright and k6. Dependency locks are included for the frontend.

## Project layout

```text
Kricbuzz/
├── backend/
│   ├── src/main/java/com/krikbuzz/
│   │   ├── ai/                 Gemini, grounding, commentary and summary workers
│   │   ├── config/             security, WebSocket origin policy, body limits
│   │   ├── controller/         authentication, matches, admin, push
│   │   ├── entity/             JPA users and locked match aggregate
│   │   ├── events/             transactional outbox publisher and reconciliation
│   │   ├── exception/          consistent API errors
│   │   ├── repository/         JPA repositories
│   │   ├── scheduler/          startup and automatic simulator
│   │   ├── scoring/            cricket domain and pure scoring rules
│   │   ├── service/            persistence, auth, predictions, chat, limits, push
│   │   ├── simulator/          one delivery transaction
│   │   └── websocket/          replay and bounded per-connection writers
│   ├── src/main/resources/db/migration/
│   └── src/test/java/com/krikbuzz/
├── frontend/
│   ├── src/{components,hooks,pages,services,stores,types}/
│   ├── public/                 stadium image, PWA manifest, icon and service worker
│   └── e2e/                    real-browser journeys
├── infrastructure/             two-instance reverse proxy
├── tests/{contract,websocket,load}/
├── docs/                       API specs, reports and engineering walkthrough
├── scripts/configure-local.py
├── docker-compose.yml
└── .env.example
```

## Architecture

See [ARCHITECTURE.md](ARCHITECTURE.md) for component responsibilities, delivery transactions, reconnect replay, AI guardrails, deployment profiles and scaling limits.

```mermaid
flowchart TD
  UI[React and IndexedDB] -->|REST and JWT| API[Spring Boot instances]
  UI <-->|Native JSON WebSocket| HUB[Local WebSocket hubs]
  TIMER[Automatic simulator] -->|Locked match aggregate and lease| PG[(PostgreSQL)]
  PG --> OUT[Transactional outbox]
  OUT --> REDIS[(Redis Pub/Sub)]
  REDIS --> HUB
  PG -->|Durable reconciliation and ordered replay| HUB
  PG --> JOB[Bounded background AI workers]
  JOB --> GEMINI[Gemini API]
  GEMINI --> VALIDATE[Verified response selection]
  VALIDATE --> PG
```

[Database ER diagram](docs/DATABASE.md). The match aggregate is stored as a versioned application JSON shape plus normalized innings, balls, player aggregates and related tables. JSON snapshots let replay deliver exactly the score associated with a sequence.

## Quick start with Docker

Requirements: Docker Engine with Compose, approximately 4 GB of available memory, ports 8088/8080 and the loopback PostgreSQL/Redis development ports free.

```bash
python3 scripts/configure-local.py
# Edit .env to configure a real GEMINI_API_KEY and supported GEMINI_MODEL.
docker compose up --build
```

Open **http://localhost:8088**. Backend health: http://localhost:8080/api/health. Swagger UI: http://localhost:8080/swagger-ui/index.html. Local administrator credentials are in your private `.env`; they are generated, not committed. Public registration always creates FAN accounts.

Without the generator, copy `.env.example` to `.env` and supply your own database password, a random JWT secret of at least 32 characters and optional administrator credentials. Never use the generated local values for a public production service.

Two instances:

```bash
# FRONTEND_URL must include http://localhost:8090 before creating the containers.
docker compose --profile scale up --build
```

Use **http://localhost:8090** for the balanced frontend/API/WebSocket entry point. The ordinary 8088 entry remains available. Both backend instances share one database and Redis. One database lease owner produces automatic deliveries; all delivery writers also serialize through the match row lock.

## Independent development

Start PostgreSQL and Redis using your own local services or `docker compose up postgres redis`. Use Java 21, Maven 3.6+, Node 22 (recommended; local verification used Node 20.10), and npm.

```bash
python3 scripts/configure-local.py
set -a
source .env
set +a
mvn -f backend/pom.xml spring-boot:run
```

In another terminal:

```bash
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. The Vite proxy defaults to backend port 8080. For a different backend, set `DEV_BACKEND_URL=http://localhost:18080` before starting Vite, or put explicit `VITE_API_BASE_URL` and `VITE_WS_BASE_URL` in `frontend/.env.local`. Public production builds should use a same-origin proxy or their actual HTTPS/WSS endpoints, never a developer's localhost address.

**This working session:** the preview is at http://localhost:5173 and this project's backends use ports **18080** and **18081**, because 8080/8081 were occupied by other applications. The temporary PostgreSQL and Redis use 55432/56379. `frontend/.env.local` selects this preview backend. Those temporary services are development verification resources; the Compose setup does not depend on them.

### Self-contained single-instance development

If PostgreSQL/Redis are unavailable, the explicit `local` Maven/Spring profile uses file-backed H2 and a thread-safe in-memory limiter. This is a development workflow, not proof of PostgreSQL or distributed behavior.

```bash
python3 scripts/configure-local.py
set -a; source .env; set +a
SPRING_PROFILES_ACTIVE=local REDIS_ENABLED=false mvn -Plocal -f backend/pom.xml spring-boot:run
```

H2 is excluded from the production jar. The Maven `local` profile adds it at runtime and writes build artifacts under `backend/target/local/`; it also selects the Spring `local` profile for `spring-boot:run`. An exact `SPRING_PROFILES_ACTIVE=local` also activates the Maven profile automatically.

The database persists under `backend/data/` when Maven runs from that module. Do not run two processes against the same H2 file.

## Environment

| Variable | Purpose |
|---|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | Compose PostgreSQL initialization |
| `DATABASE_URL` | JDBC PostgreSQL URL; Compose sets the internal hostname |
| `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Database connection credentials |
| `REDIS_URL`, `REDIS_ENABLED` | Redis connection and explicit single-instance fallback switch |
| `JWT_SECRET` | Required signing secret, at least 32 characters |
| `JWT_EXPIRATION_MS` | Token lifetime, default 86400000 |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Optional secure initial administrator |
| `SIMULATOR_ENABLED`, `SIMULATOR_INTERVAL_MS` | Automatic simulation, default true and 3000 ms |
| `FRONTEND_URL` | Comma-separated exact allowed HTTP origins for REST and WebSockets |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | Backend-only external AI configuration; select a currently supported model |
| `VITE_API_BASE_URL`, `VITE_WS_BASE_URL` | Optional public frontend endpoint configuration; blank means same origin |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | Optional browser-push credentials and contact URI |

Never put database, JWT, Gemini or private VAPID secrets in a `VITE_` variable. The backend refuses to start without its mandatory database/JWT configuration. Missing AI/push configuration is exposed as unavailable while cricket continues.

## REST API

Full schemas/examples: [OpenAPI](docs/openapi.json). Import [Postman collection](docs/Krikbuzz.postman_collection.json); signup/login automatically save the bearer token. All paths below are relative to the backend origin.

| Method | Path | Access |
|---|---|---|
| GET | `/api/health` | Public, exactly `{"status":"ok"}` |
| POST | `/api/auth/signup` | Public: `name`, `email`, `password` |
| POST | `/api/auth/login` | Public: `email`, `password` |
| GET | `/api/matches` | Public, includes `demo` |
| GET | `/api/matches/demo` | Public authoritative sequence and score snapshot |
| GET | `/api/matches/demo/balls?since=100` | Public, all committed balls after 100 ascending |
| GET | `/api/matches/demo/scorecard` | Public batting/bowling/innings aggregates |
| POST | `/api/matches/demo/predictions` | FAN/ADMIN: `innings`, `over`, `bucket` |
| GET | `/api/matches/demo/predictions/me` | Authenticated prediction history |
| GET | `/api/matches/demo/leaderboard` | Public settled points |
| GET/POST | `/api/matches/demo/chat` | Public history / authenticated moderated `text` |
| POST | `/api/matches/demo/ask` | Authenticated `question`; answer includes snapshot `seq` |
| GET | `/api/matches/demo/summaries` | Public stored highlights for current cycle |
| POST | `/api/matches/demo/simulate` | ADMIN only |
| GET | `/api/admin/status` | ADMIN only |
| POST | `/api/admin/ai/retry` | ADMIN only |
| GET | `/api/push/config` | Public push availability and public VAPID key |
| POST | `/api/matches/demo/push-subscriptions` | Authenticated browser subscription |

Errors: 400 invalid input; 401 missing/invalid JWT; 403 unauthorized role; 404 missing match; 409 duplicate/locked prediction; 422 abusive chat; 429 rate limit; 503 unavailable dependency. Signup ignores role escalation fields. Passwords need 12–72 UTF-8 bytes, uppercase/lowercase, a number and a symbol. Password hashes never appear in API views.

## WebSocket protocol

Connect to `/ws?matchId=demo&since=<last successfully processed seq>`. This is native WebSocket, not STOMP or Socket.IO. A ball contains `type:"ball"`, `seq`, cycle, innings, one-based over/delivery, players, batter/extras/total runs, legality, wicket, score, state and timestamp.

Other event types: `commentary`, `chat`, `leaderboard`, `prediction_locked`, `prediction_result`, `innings_summary`, `match_reset`, `heartbeat`. Commentary refers to an existing sequence and never advances the delivery cursor. Clients send text `pong` for application heartbeats; protocol ping/pong is also supported.

A connection registers in replay mode before the database high-water mark is captured. Concurrent events buffer. Stored balls up to the mark enter the connection's serialized queue first. Buffered balls are ordered and deduplicated under the client lock before live mode continues. A gap triggers authoritative database recovery. Slow clients have a bounded 2048-message queue and are closed rather than blocking other writers; replay streams apply backpressure separately. Browser reconnect uses capped exponential backoff and jitter.

The browser persists the sequence with its exact score/history snapshot in one IndexedDB value and processes live balls in order. It displays newest-first history, retaining 500 deliveries locally. Initial history loads the last 200; the replay API itself never silently truncates.

## Cricket and predictions

The server schedules a weighted delivery every three seconds without connected clients. A locked match aggregate, persistent lease, ball row, innings/player statistics and outbox records commit together. Sequence numbers never reset. Innings end after 120 legal balls, ten wickets or a reached target; after the second innings, the next scheduled tick starts a fresh cycle.

Wides/no-balls add extras without consuming a legal ball. No-balls set a free hit; a wide preserves it; the next legal delivery clears it. The simulator only generates bowled dismissals, suppressed on free hits and illegal deliveries. Byes/leg-byes affect team extras, not batter runs or bowler runs conceded. Overs are integer division/remainder; rates handle zero legal balls. Bowlers rotate over a five-bowler attack with at most four complete overs each.

A fan may predict only the immediate upcoming over. Once an over starts, the UI targets the following over. The first delivery, including an illegal one, marks the current over started under the same match row lock used by prediction submission. The unique user/cycle/innings/over constraint prevents duplicate entries. Completed or invalid future overs return 409.

Buckets are `0-5`, `6-10`, `11+`. Correct: 10 points. Adjacent: 3. Non-adjacent: 0. All team runs, including extras, count. An innings-ending incomplete over settles at its actual total. Settlement updates only pending predictions, then publishes real leaderboard changes. Lifetime points are summed across demo cycles with deterministic name/ID tie-breaking.

## AI and moderation

The backend uses the Gemini REST API with bounded timeouts and structured JSON. The configured model name is never hardcoded. Commentary jobs are durable and independent of delivery generation, with a bounded two-worker pool and four-attempt exponential retry. Pending/unavailable commentary is a clearly labeled deterministic match feed.

For strict grounding, Gemini chooses among supplied, independently verified sentence candidates. Only an exact verified candidate is accepted, preventing invented entities, numbers or shot details. Ask the Match retrieves a consistent persisted match snapshot and uses controlled statistical functions/templates; optional Gemini wording is restricted to verified candidates too. Unsupported questions return the specified insufficient-information sentence. This intentionally favors grounded accuracy over unrestricted language generation.

Innings summaries contain exactly three stored verified highlights and are processed asynchronously; Gemini may reorder the verified highlights. Without credentials, their source is explicitly `VERIFIED_TEMPLATE`.

Chat attempts are counted before moderation with Redis server time and one atomic sliding-window script: five attempts per rolling ten seconds. Obvious abuse returns 422 immediately. Other text must pass structured Gemini moderation; unavailable/invalid moderation returns 503 and no message is stored or broadcast. Text is rendered as React text nodes, not HTML. The single-instance local limiter is explicitly configured, never silently used during a distributed Redis outage.

## Offline, voice and push

The service worker caches the application shell and fetched static assets. IndexedDB retains the last synchronized scorecard and ball/commentary history. Offline state is visible and network actions are disabled; online recovery replays missed deliveries. A previously loaded app is needed for offline use.

Voice input is shown only when browser speech recognition exists. English/Hindi/Tamil recognition and TTS options depend on the browser; questions are reviewable before submission. Statistical intent handling is currently English; recognized Hindi/Tamil text may need editing into English. Typed input always works. Speech services may require network access.

Wicket alerts request permission only after pressing the alert button. Generate real VAPID credentials with a trusted Web Push tool, configure all three variables, then subscribe in a supported browser. HTTPS is required except trusted localhost. Subscriptions and wicket jobs persist; expired 404/410 subscriptions are removed. A unique subscription/match/sequence key and worker claim prevent repeated sends, and a stable notification tag prevents repeated display. Sending is at most once: ambiguous network failures are recorded rather than retried, so a notification can be missed. Cricket delivery never waits for push.

## Testing

```bash
mvn -f backend/pom.xml test
mvn -f backend/pom.xml verify -Pintegration  # Docker required for Testcontainers
cd frontend
npm ci
npm test
npm run build
npx playwright install chromium
npx playwright test
cd ..
BASE_URL=http://localhost:8080 python3 tests/contract/smoke.py
BASE_URLS=http://localhost:8080,http://localhost:8081 node tests/websocket/verify.mjs
k6 run -e BASE_URL=http://localhost:8080 tests/load/live.js
```

Playwright expects the frontend at 5173 and a running backend. The custom WebSocket harness uses the `ws` package installed in frontend dependencies. Run k6 from the repository root so its report lands in `docs/`. `tests/contract/engagement.py` optionally uses `ADMIN_EMAIL`/`ADMIN_PASSWORD` from the environment to verify actual settlement and server locking. Use an isolated database: contract tests create real users and predictions.

Real external AI smoke:

```bash
BASE_URL=http://localhost:8080 FAN_TOKEN=<your-token> python3 tests/contract/gemini-smoke.py
```

[Actual verification report](docs/VERIFICATION.md) records executed counts, limitations and measured latency. Raw [two-instance WebSocket](docs/websocket-results.json), [restart](docs/restart-results.json), [k6](docs/k6-results.json) and [browser](docs/playwright-results.json) reports are included when those runs complete. No 100,000-user claim is made.

## Deployment

For Render build settings, required environment variables and Maven rate-limit recovery, see [Render deployment](docs/RENDER.md).

1. Provision managed PostgreSQL and Redis on private networking; use real database credentials and TLS-enabled URLs appropriate to the provider.
2. Build the backend container and deploy it to an always-running host with Java 21, WebSocket upgrades and no idle sleep. Set secrets through the hosting platform, configure exact origins, and enable HTTPS/WSS at the edge.
3. Apply Flyway on startup using a controlled migration rollout. Back up PostgreSQL and test restoring it. Separate runtime and migration database roles for a hardened production rollout.
4. Deploy the frontend container behind the provided proxy, or build `frontend/dist` for Vercel/static hosting. Set actual public API/WSS variables before building if using different origins. Configure SPA rewrites to `index.html`.
5. Configure Gemini and run the external AI smoke. Configure VAPID and verify notification delivery with a real subscription.
6. Verify health, registration, role rejection, score progression, replay, chat, predictions and monitoring against the actual deployed URLs. No deployment was performed in this session.

The proxy must pass WebSocket Upgrade/Connection headers and keep idle timeouts longer than heartbeat intervals. Use a secret manager, HTTPS, Redis ACLs/private network access, database TLS, log retention, alerts, backups and rolling-load validation before a public launch. See [technical walkthrough](docs/WALKTHROUGH.md) for scaling limits and failure modes.

## Demo walkthrough

1. Open the home page and select **Watch live match**.
2. Watch the score and ball feed change without refresh; inspect Scorecard charts and innings totals.
3. Create a fan account; predict the upcoming over and observe server locking/result/points.
4. Open Leaderboard to see actual settled fan entries.
5. Ask “Who is the top scorer?” and inspect the verified sequence. Try an unavailable historical question to see the refusal.
6. With Gemini configured, send a cricket chat message from a second browser and watch it appear; abuse is rejected and excessive attempts are rate limited.
7. Disable browser networking: the saved scoreboard remains visible as offline. Reconnect and inspect ordered catch-up.
8. Sign in with the environment-provisioned administrator and inspect `/admin`; generate an extra delivery without resetting the stream.
9. Optionally enable wicket alerts or use voice input in a supported browser.

## Known limitations

- External Gemini, VAPID and a public deployment were unavailable; those integrations are implemented but have not passed real-service acceptance tests. Fallback-only operation does not satisfy the full AI evaluation.
- Docker/Compose could not be executed here. Testcontainers is configured but skips without Docker. Real local PostgreSQL/Redis checks were run separately.
- Capacity evidence is limited to short local 50-client runs, not sustained production traffic or 100,000 fans.
- JSON match aggregates couple scoring schema changes to application migrations; real player rosters are fixed simulator fixtures, not a current selection or live sports provider.
- Dismissals are limited to bowled; run-outs, catches, reviews, substitutions, rain and DLS are not simulated. No invalid free-hit bowled dismissal is permitted.
- AI language is constrained to verified candidates; unrestricted tactical advice and non-English question intent are outside the implemented retrieval layer.
- Push uses at-most-once sending; ambiguous delivery errors can lose an alert. No guarantee of operating-system notification delivery is possible.
- New browsers initially render 200 historical balls; local offline history is capped at 500. Full persisted replay remains available through the required API.
- Sessions use browser session storage; refresh-token rotation, email verification, account recovery, advanced abuse defenses and outbox/archive retention require further production hardening.
- The durable outbox and ball tables grow indefinitely; add a retention/archive design that preserves required replay before a long-running public deployment.

## Attribution

The bundled stadium image is downloaded from Unsplash (`photo-1540747913346-19e32dc3e97e`) under the Unsplash license. It is stored locally to avoid a broken runtime image dependency. Fonts are Google Fonts: Barlow Condensed and DM Sans, with system fallbacks. The logo and interface are original SVG/CSS.

### Google sign-in setup

Create a Web application OAuth client in Google Cloud Console and add `http://localhost:5173` (and your production frontend origin) to Authorized JavaScript origins. Set `GOOGLE_CLIENT_ID` in the root `.env`, export it before starting Maven, or set it in your backend hosting environment. Compose forwards this variable automatically. Restart the backend after changing it. No Google client secret is needed for this ID-token flow. The frontend reads the public client ID from `/api/auth/google/config`.

Google tokens are verified on the backend for signature, issuer, audience, expiry, and verified email. Google identities use their stable subject ID. Google accounts create FAN users only; existing password accounts are not automatically linked by email. Without a client ID the page shows that Google sign-in is unavailable. Password eye buttons work independently on login, signup, and password confirmation.
# Krikbuzz
