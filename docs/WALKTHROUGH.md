# Engineering walkthrough

## 1. A reconnecting fan receives missed deliveries

A fan last processed 103 and reconnects with `since=103`. The server registers that connection in replay mode before reading the committed high-water mark. Concurrent broadcasts buffer for that client. It reads every stored delivery after 103 through the captured mark, ordered ascending, and queues those before live messages. Under the client monitor, it merges/deduplicates buffered balls and switches to live mode. If 108 arrives after 106, PostgreSQL supplies 107 before 108. The browser also verifies sequence continuity and processes recovered balls before advancing its cursor. Score and sequence persist together in IndexedDB.

Replay does not depend on Redis durability. Healthy writers have serialized, bounded queues. Large replay applies backpressure on the replay task, and a slow live subscriber is closed rather than blocking all other sessions. Virtual-thread writers isolate socket I/O. A one-second match-group reconciliation reads missing balls even after subscriber failure.

## 2. AI cannot invent statistical claims

The retrieval layer selects persisted match aggregates and known statistical functions. It captures the sequence associated with that snapshot. The model receives verified candidate answers/sentences and untrusted user text as data, with a fixed system instruction. Only an exact verified candidate is accepted. A numerically plausible but false sentence is rejected too; validation is stronger than checking whether a number happened to appear somewhere in the prompt. Unsupported questions return the specified refusal. There is no model-provided SQL or arbitrary tool execution.

This is deliberately constrained AI generation. It sacrifices broad linguistic variety and unsupported tactical answers for checkable factual output. Without Gemini, straightforward statistical templates remain available and are identified as verified statistics, not AI output. Actual Gemini quality/availability requires a separate smoke run with credentials.

## 3. Behavior with 100,000 fans

No test supports a 100,000-fan claim. The recorded evidence is 50 local clients. With 100,000 connections, application instances, reverse-proxy file descriptors, TLS CPU, operating-system socket limits and memory must all be sized and measured. A ball carries a full aggregate snapshot; even 5 KB per message means roughly 500 MB of uncompressed outbound data for one ball broadcast to 100,000 clients, before protocol/TLS overhead. At one ball per three seconds this alone is substantial bandwidth. Chat fan-out can dominate ball traffic.

At that scale, reduce live payload sizes, shard matches, bound chat rates per room, add dedicated fan-out gateways, control replay concurrency, monitor queue saturation and deploy enough network capacity. Database reconciliation is grouped by match rather than per connection; replay remains a database workload requiring indexes and capacity controls. Load-test sustained, burst, reconnect-storm and slow-client scenarios. Published outbox rows and ball history need an explicit retention/archive strategy. Redis Pub/Sub is a distribution hint; durable PostgreSQL catch-up is required after loss.

## 4. Why WebSockets instead of polling

Each committed delivery can reach all connected subscribers over an existing full-duplex connection. Polling adds a request per fan per interval, duplicate snapshots and latency determined by polling cadence. WebSockets also carry chat, prediction results and commentary independently of score events. Heartbeats and replay are necessary because an open socket alone does not guarantee reliable application-level delivery.

## 5. Transactions prevent duplicate deliveries

Every writer acquires the database's pessimistic match row lock. It reads the latest persisted sequence and cricket state, computes one valid delivery, increments the sequence, inserts the ball, updates innings/player aggregates and appends outbox events in the same transaction. A unique match/sequence constraint is the final guard. Rollback exposes neither the ball nor an outbox event. Subscribers only see rows/events read after commit. The sequence counter never resets between match cycles.

A database lease elects one automatic simulator using ownership and expiry under the same match lock. A paused expired leader must reacquire the lock and check ownership before writing. Expiry uses wall-clock timestamps, so synchronizing backend clocks remains operationally important. Manual ADMIN deliveries serialize through the identical scoring path.

## 6. Predictions lock atomically

Prediction submission and simulation both lock the match aggregate first. A prediction can only target the immediate upcoming over. An over's `started` flag is set for its first delivery even if that delivery is illegal. A submission that acquires the lock after that change cannot target that over. Two concurrent submissions for the same fan/over are additionally rejected by a unique database constraint. Settlement counts all persisted team runs in that over, updates pending rows once and appends prediction/leaderboard events in the delivery transaction. An incomplete final over is settled too.

## 7. AI processing is independent of live scores

The delivery transaction creates a durable job but never calls Gemini. Outbox publishing and socket delivery proceed separately. A two-worker, 32-queued-job executor makes external requests with connect/read deadlines. Failed jobs retry with backoff up to four attempts, then remain inspectable/retryable. The delivery has immediate labeled fallback commentary. A successful job updates that same stored ball and publishes a separate `commentary` event referencing its sequence. Summary work uses its own bounded dispatch, and push work uses another queue. The Spring scheduling pool prevents a delayed publishing/reconciliation task from monopolizing the simulator timer.

## 8. Redis distributes across instances

Every instance has local sessions and a Redis pattern subscription to match-specific channels. A publisher reads committed outbox rows and publishes their event IDs. Local deduplication makes duplicate outbox publishes harmless. Independently, every instance tails the durable outbox after its own cursor and periodically reconciles ball sequences. This closes the Redis Pub/Sub durability gap for ball, chat and other event types. During a Redis outage, scoring and PostgreSQL-to-local-session catch-up continue; distributed chat writes fail temporarily rather than bypassing rate limits.

Multiple publishers can race and publish the same event, so deduplication is part of correctness, not an optional optimization. Replay deduplicates balls by persistent sequence. The browser deduplicates ancillary events by outbox event ID. A recovered instance starts with a fresh in-memory cursor and clients recover from persisted REST/WebSocket history.

## Operational boundaries

The implementation is suitable for local review and measured evaluation, with explicit external-service blockers. It has not been certified for a public production launch. Add provider-specific TLS/secrets integration, retention policies, telemetry/alerts, email recovery, refresh-token design and longer failure/load testing before public exposure. Browser push is at most once and may lose an ambiguous send rather than risk duplicate delivery.
