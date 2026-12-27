# Requirements audit — 27 December 2026

Verdict: core local implementation is present; full mandatory acceptance and public deployment are not complete. This audit checks the current local H2 single-instance server at port 18080 and frontend at 5173. Earlier PostgreSQL/two-instance evidence remains in VERIFICATION.md; it was not rerun as a two-instance deployment today.

| Requirement | Result and limits |
| --- | --- |
| Architecture / contract | All required REST routes and native `/ws?matchId=demo&since=...` exist. Current API contract smoke passed, including signup/login, stored ball replay, predictions, abuse 422, grounded ask, and simulation 401/403. |
| M1 Auth / roles | Pass locally. BCrypt, bearer JWT, FAN signup and ADMIN simulation enforcement. Google integration added separately; client ID remains empty, so real Google login is not verified. |
| M2 Live feed | Pass locally. Persistent sequence, stored deliveries, legal-ball overs, rates and looped demo simulator. Default scheduled cadence is 3000 ms; scheduling is not a hard real-time guarantee during overload/outages. |
| M3 Realtime | Current 50-client single-instance check passed: 400/400 expected deliveries, no missing/duplicate balls or gaps, maximum live latency 122 ms, all five reconnecting clients recovered. Same-host measurement; not proof of deployed Internet latency. Historical two-instance check: 450/450, maximum 200 ms. |
| M4 Predictions | Implemented and tested. Transactional match lock and unique per-user/cycle/innings/over constraint, first-delivery locking including illegal deliveries, 10/3/0 settlement and leaderboard events. Current contract verified submission and duplicate rejection; prior settlement/concurrency evidence is in VERIFICATION.md. |
| M5 Fan chat | Partial operational acceptance. Stored realtime chat, five-attempt sliding window and moderation are implemented/tested. Obvious abuse returned 422. A safe real chat returned 503 because Gemini is failing; successful real AI-approved chat remains unverified. |
| M6 AI | Partial operational acceptance. Grounded question and unsupported-question refusal passed. Commentary workers do not block scoring. Six recent balls had FALLBACK commentary; no successful per-ball AI guarantee. Direct Gemini request returned 429 RESOURCE_EXHAUSTED. Configured credentials alone do not prove functionality. |
| M7 Product quality | Current production build, seven frontend tests and four desktop/mobile browser journeys passed. Browser journeys cover signup, score progression, scorecard, assistant, viewport overflow, offline display and reconnect. Fixed an ambiguous confirmation eye-button label found during this audit. Keyboard/screen-reader basics exist; no comprehensive accessibility certification claimed. |
| G1 Redis / two instances | Implemented with historical local two-instance delivery/recovery evidence; current running local profile uses H2/in-memory limiter and is single instance. |
| G2 Three-highlight summary | Implemented asynchronously, with verified-template fallback. Real successful AI summary not verified under current provider failure. |
| Push bonus | Implemented; variables filled, but supported-browser subscription and actual wicket notification delivery remain unverified. |
| PWA / offline bonus | Manifest, service worker and IndexedDB snapshots implemented; current offline/reconnect browser journeys passed. Offline cold-start/installability on a production HTTPS origin is not certified by these tests. |
| Voice bonus | Browser recognition/TTS integration exists. Real microphone/browser acceptance not run; availability depends on browser. |
| Engineering | Latest backend run: 19 tests passed; frontend: 7 tests passed; browser: 4 passed; build passed. Contract and WebSocket checks passed as above. Existing commits/docs present; recent Google/eye-button changes remain uncommitted. Docker/Testcontainers and public deployment remain unverified. |

## Remaining acceptance work

1. Resolve the Gemini 429 quota/rate-limit condition, then verify successful safe-chat moderation, per-ball AI commentary and three-highlight AI summaries. No claim that every ball receives AI commentary is justified while retries can fail permanently.
2. Verify actual push delivery and voice input in supported browsers.
3. Execute Docker/Compose and PostgreSQL/Redis integration on the target setup; configure HTTPS/WSS, exact origins, secrets and persistence.
4. Deploy a public URL, repeat the 50-client/reconnect test there, and complete end-to-end functional acceptance.
5. Run sustained load and reconnect storms before making large-capacity claims. 100,000 fans remain untested.

## Walkthrough notes

Reconnect: register session in replay mode, capture committed high-water mark, send persisted balls in ascending order, merge/deduplicate buffered balls, then switch to live. Browser persists the processed sequence with its snapshot.

Grounding: answers derive from stored match data and controlled statistical functions. Gemini can select only exact independently verified candidates. Unsupported questions receive a refusal; fallback statistics are not represented as successful AI generation.

100,000 fans: the first bottleneck is not established by tests. Likely pressure points include outbound bandwidth/full score snapshots, socket memory/file descriptors, TLS/proxy capacity, chat fan-out and simultaneous replay database load. See WALKTHROUGH.md for capacity limits and proposed mitigations.
