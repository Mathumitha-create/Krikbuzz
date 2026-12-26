# Executed verification — 26 December 2026

This report distinguishes executed checks from implemented external integrations. Tests used Java 21.0.13.1, Maven 3.8.7, Node 20.10.0, PostgreSQL 16.16, Redis 7.0.15 and Chromium on one Linux host. Backends ran on 18080/18081 and the frontend on 5173. PostgreSQL/Redis binaries were unpacked into `/tmp` because Docker is unavailable. No public deployment was performed.

## Build and functional checks

| Check | Actual result |
|---|---|
| Maven backend package and JUnit/Mockito tests | **17 passed, 0 failures/errors** |
| Vitest/React Testing Library | **5 passed** |
| TypeScript and Vite production build | **Passed** |
| Playwright desktop/mobile | **4 passed** |
| Mandatory API smoke against PostgreSQL | **Passed**; raw statuses in `api-contract-results.txt` |
| Distributed chat rate limit | **Passed**: 422 × 5, then 429 across alternating instances |
| Real prediction settlement | **Passed**: 7 actual runs, correct 6–10 bucket, 10 points |
| Prediction uniqueness and server locking | **Passed** in real API and concurrent tests |
| Swagger UI | **HTTP 200** on the running backend |
| Production frontend dependency audit | **0 known vulnerabilities at execution time** |
| Testcontainers profile | **1 skipped** because Docker is absent; not counted as passed |
| Real Gemini external smoke | **Not executed**: no API key/model supplied |
| Real VAPID push delivery | **Not executed**: no VAPID configuration/browser subscription supplied |
| Docker/Compose and production deployment | **Not executed** |

The backend suites cover cricket extras/free hits, strike changes, innings/chase completion, rate and prediction buckets, randomized scoring invariants, real BCrypt/JWT signup/login and role checks, monotonic persistence, prediction conflicts, rate windows, unsupported AI claims and concurrency. One concurrency check runs 24 simultaneous delivery writes and verifies a contiguous stream. Another sends 12 concurrent duplicate prediction submissions and accepts exactly one.

Mocked-Gemini integration checks confirm approved chat is persisted only after approval, rejected/unavailable moderation never persists text, delayed AI allows another delivery to commit, and a verified commentary result is stored. These are deterministic test mocks, not evidence of live Gemini service behavior.

The browser journeys register/login, follow live scores, inspect the scorecard and assistant, check viewport overflow, hold networking offline for 5.5 seconds, preserve the score and confirm sequence progress after reconnection.

## Native WebSocket harness: two backend instances

Source: `tests/websocket/verify.mjs`. Raw output: [`websocket-results.json`](websocket-results.json).

| Metric | Measured |
|---|---:|
| Concurrent clients | 50 |
| Backend instances | 2 |
| Starting sequence | 437 |
| Ending sequence | 446 |
| Expected balls per client | 9 |
| Expected client deliveries | 450 |
| Received client deliveries | 450 |
| Missing | 0 |
| Duplicates | 0 |
| Sequence gaps | 0 |
| Maximum latency | 200 ms |
| P50 | 61 ms |
| P95 | 195 ms |
| P99 | 200 ms |
| Reconnecting clients | 5 |
| All reconnecting clients caught up | True |

Five clients disconnect for 6.5 seconds and reconnect using their last processed sequences. Expected counts are computed from the authoritative final database high-water mark for every client, including disconnected clients. Latency compares the server event timestamp with client receipt on the same host. Replay latency is excluded for reconnecting clients; it is not presented as healthy live delivery latency. This is a short local test, not a long-duration production capacity guarantee.

## k6: 50 clients and 100 socket sessions

Source: `tests/load/live.js`. Raw output: [`k6-results.json`](k6-results.json).

- 50 virtual users; each disconnects for five seconds and reconnects, creating 100 sessions.
- 850 ball messages received; 0 detected sequence gaps and 0 duplicate messages.
- 950 checks passed; 0 failed.
- Live maximum **171 ms**, P50 **85 ms**, P95 **147.15 ms**, P99 **168.01 ms**.
- All configured thresholds passed, including P99 below one second, ordered deliveries and no detected gaps/duplicates.

The k6 scenario checks sequence continuity while connected and across reconnection. The independent native harness additionally checks the exact expected final delivery set. k6 latency samples exclude its explicit replay phase. This run used a single backend endpoint while the second instance shared the same simulator/database/Redis.

## Restart and Redis outage recovery

[`restart-results.json`](restart-results.json): both backend instances restarted with the same PostgreSQL database. The pre-restart sequence was 232; after restart it was 239. The saved pre-restart score exactly matches the stored ball snapshot. New sequences were contiguous and never reset.

[`redis-recovery-results.json`](redis-recovery-results.json): the isolated test Redis stopped for 7.5 seconds and was restarted. The connected client received all 4 expected balls, with 0 missing and no sequence gaps; maximum latency was 169 ms. PostgreSQL outbox/ball reconciliation kept the local live feed moving during the outage. Distributed chat writes deliberately return a dependency error during an unavailable Redis limiter.

## Evidence files

- `backend-test-results.txt`: JUnit/Mockito suite counts.
- `frontend-test-results.txt` and `frontend-build-results.txt`: actual Vitest/build output.
- `playwright-results.json`: actual desktop/mobile run.
- `api-contract-results.txt` and `engagement-results.txt`: actual REST status/results.
- `testcontainers-results.txt`: explicit skipped Docker-dependent suite.
- `frontend-production-audit.json`: the executed production-only npm audit.

## Remaining acceptance work

Supply real Gemini and VAPID credentials, run the external AI smoke and supported-browser push journey, execute Compose/Testcontainers on a Docker host and verify actual deployed URLs. Run sustained load, reconnect-storm, slow-client and multi-host failure scenarios before a production readiness claim. Unrestricted AI language, broad multilingual intent handling and a 100,000-fan capacity claim are not supported by this evidence.
