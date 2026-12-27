# Krikbuzz Live architecture

Krikbuzz Live is a mobile-first cricket match centre built with React and a Java 21 / Spring Boot 3.5 backend. A server-side simulator drives the looping `demo` match. PostgreSQL is the source of truth for scores, deliveries, users, predictions and chat; native WebSockets distribute committed updates to browsers.

This document describes the implemented system. A public deployment, external AI delivery and large-scale capacity require separate verification; implementation does not establish those guarantees.

## System overview

```mermaid
flowchart TD
    FAN[React client] -->|REST and bearer JWT| API[Spring Boot API]
    FAN <-->|JSON events and sequence replay| HUB[WebSocket hub per instance]
    FAN --- OFFLINE[Service worker and IndexedDB]
    TIMER[Simulator scheduler] --> SIM[Transactional scoring service]
    API --> SIM
    API --> DB[(PostgreSQL)]
    SIM --> DB
    DB --> OUT[Durable outbox]
    OUT --> BUS[Event publisher and reconciliation]
    BUS <-->|Match channels| REDIS[(Redis Pub/Sub)]
    BUS --> HUB
    DB --> WORKERS[Bounded commentary and summary workers]
    WORKERS --> GEMINI[Gemini API]
    GEMINI --> CHECK[Verified candidate validation]
    CHECK --> DB
    DB --> PUSH[Background wicket notification worker]
    PUSH --> BROWSER[Browser push service]
```

The backend modules run in each application instance rather than as independently deployed microservices. Redis connects the local WebSocket hubs when several instances share the same PostgreSQL database. A database lease selects the automatic simulator owner.

## Components and source map

| Component | Responsibility | Implementation |
| --- | --- | --- |
| Client | Routing, mobile layouts, scorecard, fan interactions and authentication | [frontend/src](frontend/src) |
| Live client state | Socket lifecycle, ordered delivery processing, recovery and offline snapshots | [useLive.ts](frontend/src/hooks/useLive.ts), [offline.ts](frontend/src/services/offline.ts) |
| HTTP API | Validation, authentication endpoints and match operations | [controller](backend/src/main/java/com/krikbuzz/controller) |
| Security | JWT validation, role checks and allowed origins | [Security.java](backend/src/main/java/com/krikbuzz/config/Security.java), [WebSockets.java](backend/src/main/java/com/krikbuzz/config/WebSockets.java) |
| Scoring | Cricket rules, locked state updates, persistence and settlement | [Cricket.java](backend/src/main/java/com/krikbuzz/scoring/Cricket.java), [Simulator.java](backend/src/main/java/com/krikbuzz/simulator/Simulator.java) |
| Persistence | JPA user/match entities and parameterized JDBC queries | [MatchService.java](backend/src/main/java/com/krikbuzz/service/MatchService.java), [migrations](backend/src/main/resources/db/migration) |
| Event distribution | Durable outbox, Redis delivery and reconciliation | [EventBus.java](backend/src/main/java/com/krikbuzz/events/EventBus.java) |
| WebSockets | Per-session queues, ordered replay, deduplication and heartbeats | [Hub.java](backend/src/main/java/com/krikbuzz/websocket/Hub.java) |
| AI | Commentary, stored-data questions, summaries and candidate validation | [ai](backend/src/main/java/com/krikbuzz/ai) |
| Fan interactions | Prediction submission, moderated chat, rate limits and notifications | [service](backend/src/main/java/com/krikbuzz/service) |

## Delivery transaction and cricket state

The scheduler attempts a delivery every 3 seconds by default, without requiring a connected browser. Startup creates the `demo` match. After both innings finish, a subsequent tick starts another cycle; the persistent delivery sequence continues increasing across innings, cycles and process restarts.

Each simulator write acquires the database match-row lock. The automatic writer also checks its database lease. Within one transaction it computes a delivery, updates the score and player/innings aggregates, increments the sequence, stores the ball snapshot, settles eligible predictions, and creates durable events/background jobs. Rollback exposes neither a partial scoreboard nor its outbox records. Manual simulation uses the same scoring path and requires ADMIN authorization.

Only legal deliveries advance overs. Wides and no-balls count toward team runs without consuming a legal ball. The engine handles extras, free hits, strike rotation, innings limits and successful chases. Dismissals currently model bowled outcomes; broader cricket rules such as DLS and reviews are outside the simulator.

The three-second scheduler is not a hard real-time guarantee during downtime, database failure or overload. An always-live deployment needs an always-running host and healthy backing services.

## Storage and consistency

PostgreSQL stores product data and durable work. JPA manages the user and match entities; related JDBC operations participate in application transactions. Flyway migrations define the schema, and Hibernate validates it on startup.

- `matches` stores the latest sequence and aggregate state; `balls` stores immutable delivery facts and score/state snapshots, with commentary updated separately.
- `match_cycles`, `innings` and `player_stats` retain cycle and statistical data.
- `predictions` and `chat_messages` store fan interactions; `users` stores normalized emails, password hashes, roles and optional Google subjects.
- `outbox_events`, `ai_jobs`, `innings_summaries`, `push_jobs` and `simulator_leases` coordinate delivery and background work.

Unique constraints protect `(match_id, seq)` and one prediction per user/cycle/innings/over. Redis is not the authoritative delivery history. See the [database model](docs/DATABASE.md) for tables, relationships and indexes.

## Reconnect replay and fan-out

A reconnecting browser sends its last successfully processed sequence using `/ws?matchId=demo&since=<seq>`.

1. The hub registers the session in replay mode before capturing the committed high-water mark. Concurrent broadcasts buffer for that session.
2. It reads every stored ball after the supplied sequence through that mark, ordered ascending, and queues those deliveries first.
3. Under the session lock, it orders and deduplicates buffered balls before switching to live delivery. A detected sequence gap triggers database recovery.
4. The browser checks continuity and persists its processed sequence together with the corresponding score/history snapshot in IndexedDB.

Each connection has a serialized writer on a Java virtual thread and a bounded 2048-message outbound queue. Replay applies backpressure; a slow live consumer is disconnected rather than blocking all fans. Heartbeats detect stale sessions. Later commentary events refer to a ball's existing sequence and do not advance the delivery cursor.

The outbox publisher sends match events through Redis Pub/Sub. Each instance also tails the durable database outbox and reconciles ball sequences. Event IDs and delivery sequences support deduplication when publishers race or Redis redelivers indirectly through recovery. Pub/Sub alone cannot recover missed messages; PostgreSQL supplies durable replay.

## Authentication and authorization

Email/password signup creates FAN users. Passwords use BCrypt; signed, expiring JWTs authorize protected operations. Server-side role checks protect simulation and administrative actions. The client keeps its application token and user view in session storage.

Google sign-in uses a click-driven popup or same-tab authorization-code redirect. The backend validates browser-bound state, exchanges the code with PKCE, and verifies the Google ID token signature, issuer, audience, expiry, nonce and verified-email claim. A short-lived, verifier-bound, single-use handoff returns the application JWT through a POST exchange; Google tokens and application JWTs do not appear in callback URLs. Legacy direct ID-token login is retained for compatibility. See [Google authentication](docs/GOOGLE_AUTH.md) for the flow and production setup. The Google subject identifies returning users. New Google users receive FAN accounts; existing password accounts are not automatically linked by matching email. A configured Google client ID and authorized frontend origin are required.

Secrets remain in environment settings. CORS and WebSocket origin policies use the configured frontend origins. Email verification, account recovery and refresh-token rotation remain production-hardening work.

## Predictions, leaderboard and chat

Prediction submission and the simulator lock the same match row. A fan can target the immediate upcoming over; the first delivery locks that over even when the delivery is illegal. A unique database constraint prevents duplicate submissions. Settlement counts team runs, including extras, and awards 10 points for the correct bucket, 3 for an adjacent bucket and 0 otherwise. An innings-ending incomplete over also settles. Prediction results and leaderboard events are persisted and broadcast.

Chat attempts are limited to five per rolling ten seconds per user. Redis server time and one Lua operation provide shared limits across instances. The explicit local profile uses a single-process in-memory limiter. A Redis outage returns an error rather than silently bypassing distributed limits.

Obvious abuse is rejected immediately. Other messages require an affirmative AI moderation result before persistence and broadcast. Rejected abuse returns HTTP 422, excess attempts return 429, and unavailable moderation returns 503. This means normal chat is unavailable when the AI provider is unavailable.

## AI grounding and background work

The scoring transaction does not call Gemini. It records a durable commentary job and immediate, labeled fallback text. Bounded workers make external requests with deadlines and retry failed work; exhausted commentary jobs remain inspectable/retryable. Successful commentary updates the stored ball and broadcasts a separate event. AI success for every ball cannot be guaranteed during provider outages or quota exhaustion.

Commentary receives verified delivery facts and candidate sentences. The result must exactly match an allowed candidate. Ask the Match computes supported answers from persisted statistics, passes verified candidates for optional Gemini wording, and refuses unsupported questions. Model-generated SQL or arbitrary external facts are not accepted. Template answers remain explicitly identified as verified statistics when AI wording fails.

Innings summary work stores exactly three verified highlights; AI may select their ordering. The design favors auditable facts over unrestricted generation. Commentary and summary fallbacks are not evidence of successful external AI delivery.

## HTTP and WebSocket contract

| Interface | Purpose |
| --- | --- |
| `GET /api/health` | Returns `{"status":"ok"}`; a liveness response, not a complete dependency/readiness check |
| `POST /api/auth/signup`, `POST /api/auth/login` | Return an application token and user |
| `GET /api/matches` | Lists persisted matches |
| `GET /api/matches/:id/balls?since=<seq>` | Returns all stored balls after the sequence |
| `/ws?matchId=<id>&since=<seq>` | Replay followed by live JSON events; ball events have `type:"ball"` and increasing `seq` |
| `POST /api/matches/:id/predictions` | Submit `{innings,over,bucket}` |
| `GET /api/matches/:id/leaderboard` | Read settled points |
| `POST /api/matches/:id/chat` | Submit moderated `{text}` |
| `POST /api/matches/:id/ask` | Submit `{question}` and receive an answer with snapshot metadata |
| `POST /api/matches/:id/simulate` | ADMIN-only manual delivery |

See [OpenAPI](docs/openapi.json) and the [Postman collection](docs/Krikbuzz.postman_collection.json) for the documented API. Later-added Google endpoints are described in the README and controller implementation.

## Offline, voice and push

The PWA service worker caches the shell/static resources, while IndexedDB stores score/history snapshots. A previously loaded client can show saved scores offline, disable network actions, and recover missed deliveries on reconnection. It does not manufacture live updates while disconnected.

Voice questions and speech output use browser recognition/TTS APIs where supported. Availability and supported languages depend on the browser; statistical intent handling is currently English.

Wicket notifications use stored subscriptions, VAPID credentials and bounded background workers. Expired subscriptions are removed. Push uses at-most-once sending: ambiguous network failures can lose an alert. Real delivery needs a supported browser, permission, valid credentials and a secure origin.

## Deployment and profiles

The production Docker image builds with Maven 3.9.11 and Java 21, then runs the packaged app on Java 21 as a non-root user. Maven uses the configured Central mirror and bounded transfer retries. Spring Boot listens on `0.0.0.0` and `${PORT:8080}` for Render.

Production selects PostgreSQL explicitly. `DATABASE_URL` is a complete JDBC URL used unchanged; `DATABASE_USERNAME` and `DATABASE_PASSWORD` supply credentials separately. H2 is excluded from the default production jar. The explicit Maven/Spring `local` profile adds H2 at runtime and builds separately under `backend/target/local/`; H2-backed Spring tests select the test profile.

Deployments need PostgreSQL, Redis, exact frontend origins, HTTPS/WSS, secrets and backups. Separate frontend hosting requires public API/WebSocket build URLs. See [Render deployment](docs/RENDER.md) for exact service settings, environment variables and conflicting override cleanup. Local environment files are ignored by Git and excluded from Docker build contexts.

## Scaling limits and verification

Recorded evidence covers 50 local WebSocket clients, including reconnect recovery and an earlier two-instance run. It does not establish subsecond delivery for every Internet client or capacity for 100,000 fans.

At larger scale, likely pressure points are outbound bandwidth from full score snapshots, socket memory/file descriptors, proxy/TLS capacity, chat fan-out and simultaneous database replay. The first bottleneck must be measured. Candidate improvements include smaller event payloads, dedicated fan-out gateways, match sharding, room-level chat limits, replay admission control and sustained-load testing. Ball/outbox growth also needs a retention policy that preserves the replay contract.

Validation is layered across backend tests, datasource/profile tests, frontend tests, browser journeys, API contracts, WebSocket harnesses and load scenarios. External AI, push and public deployment acceptance remain separate checks. See [verification evidence](docs/VERIFICATION.md), the [requirements audit](docs/REQUIREMENTS-AUDIT.md), and [engineering walkthrough](docs/WALKTHROUGH.md) for executed results and limitations.
