# Database model

Flyway migrations are authoritative. PostgreSQL stores all product data; JPA manages users and the locked match aggregate, and parameterized JDBC participates in the same transactions for related tables.

```mermaid
erDiagram
  users ||--o{ predictions : submits
  users ||--o{ chat_messages : posts
  users ||--o{ push_subscriptions : subscribes
  teams ||--o{ players : contains
  matches ||--o{ match_cycles : repeats
  matches ||--o{ balls : streams
  matches ||--o{ outbox_events : publishes
  matches ||--|| simulator_leases : elects
  match_cycles ||--o{ innings : contains
  match_cycles ||--o{ predictions : scopes
  match_cycles ||--o{ player_stats : aggregates
  match_cycles ||--o{ innings_summaries : summarizes
  match_cycles ||--o{ balls : contains
  players ||--o{ balls : participates
  push_subscriptions ||--o{ push_jobs : receives
  users {
    varchar id PK
    varchar email UK
    varchar password_hash
    varchar role
  }
  matches {
    varchar id PK
    bigint last_sequence
    text state
    varchar current_cycle_id
  }
  balls {
    varchar id PK
    varchar match_id FK
    bigint seq UK
    int innings_number
    int over_number
    int delivery_number
    text payload
    text score_snapshot
  }
  predictions {
    varchar id PK
    varchar user_id FK
    varchar match_cycle_id FK
    int innings_number
    int over_number
    varchar bucket
    int points
    varchar status
  }
```

Important constraints: unique `(match_id, seq)` on balls; unique `(user_id, match_cycle_id, innings_number, over_number)` on predictions; unique normalized email; unique push endpoint hash and `(subscription_id,match_id,seq)` notification job. Indexes support ordered replay, over settlement, chat history and pending background work.

`matches.state` contains current and completed innings, individual batting/bowling statistics, extra breakdowns, partnerships and fall of wickets. The normalized innings and player_stats rows are transactionally maintained alongside it. Each ball has its own score and state snapshot so the client cursor is never paired with a different scoreboard.

`outbox_events` contains committed JSON events. `ai_jobs` persists commentary attempts and next retry; `innings_summaries` acts as its own background-work ledger. `simulator_leases` elects an automatic producer under the same match lock used for scoring. `initialization_lock` serializes first-start fixtures across processes. `moderation_audit` records verdicts without storing rejected message content.
