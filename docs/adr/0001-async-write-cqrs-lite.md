# ADR 0001: Async writes through Kafka (CQRS-lite), not synchronous REST-to-DB

## Status

Accepted. This has been the shape of the service since the first commit;
this ADR documents the reasoning after the fact, since it's the single
decision everything else (idempotency, manual ack, DLQ, the `202` status
code) hangs off of.

## Context

`POST /matches/{id}/events` is the hot path: goals, cards and substitutions
arrive here, potentially bursty (several events in the same minute during
a chaotic passage of play) and from a source (an external feed, or a
human operator) that can and will redeliver the same event more than once.

Two shapes were available for this endpoint:

1. **Synchronous write-through** - `MatchController` calls straight into a
   service that validates, locks the `Score` row, and writes `Event` +
   `Score` + `Match` in one request-thread transaction, then returns `200`
   once committed.
2. **Async via a broker** - the controller validates and publishes a
   message, a separate consumer applies it to the database, and the
   controller returns before that consumer has run.

This service does (2): `MatchController.publishEvent` → `MatchService` →
`MatchEventProducer` → Kafka topic `match-events` → `MatchEventConsumer` →
`MatchEventProcessor` (`@Transactional`) → Postgres. Reads
(`GET /matches/{id}/score`, `GET /matches/{id}/events`) go straight to the
database with no broker involved - hence "CQRS-*lite*": the write and read
paths are split, but there's one database and one row-per-entity schema,
not separate read/write models or a projection pipeline.

## Decision

Keep writes asynchronous through Kafka, keep reads synchronous against
Postgres, and be explicit about it in the API: `POST /matches/{id}/events`
returns `202 Accepted` with just an event ID, not `200`/`201` with the
applied state. A client that needs to see its own write has to poll
`GET /matches/{id}/score` or `/events` afterward - there is intentionally no
read-your-writes guarantee from the write endpoint itself.

This decision is what makes the following downstream choices necessary and
correct, not incidental:

- **Idempotent consumer** (`EventRepository.existsByExternalId`) - a broker
  only gives at-least-once delivery, so the consumer has to de-duplicate
  something the producer side can't fully prevent.
- **Manual ack, committed after the DB write** (`ack-mode: manual_immediate`
  in `application.yml`, `Acknowledgment.acknowledge()` at the end of
  `MatchEventConsumer.onMatchEvent`) - without this, a crash between "Kafka
  delivered the record" and "Postgres committed it" silently loses the
  event instead of replaying it.
- **Dead letter topic + exponential backoff**
  (`KafkaErrorHandlingConfig`, `app.kafka.consumer-retry.*`) - synchronous
  write-through can return `500` and let the caller decide whether to
  retry; an async consumer has no caller left to hand the failure back to,
  so it needs its own retry/DLQ policy or a bad record wedges the
  partition forever.
- **`SELECT FOR UPDATE` on `Score`** (`ScoreRepository.findWithLockByMatchId`)
  - serializes concurrent goal events for the same match, which matters
  more here than in a synchronous design because a consumer rebalance or a
  burst of redeliveries can produce genuine concurrent writers against the
  same row, not just concurrent HTTP requests.

## Consequences

**What this buys:**

- The write endpoint's latency is decoupled from Postgres/lock contention -
  publishing to Kafka is fast and the 202 response doesn't wait on a
  row lock that a concurrent goal event for the same match might be
  holding.
- Backpressure is visible and bounded by the topic instead of by HTTP
  request queueing: a slow consumer shows up as growing
  `kafka.consumer.lag` (see `ConsumerLagMetrics`) and growing
  `match.events.processing` latency (see `MatchEventProcessor`), not as
  timed-out client requests.
- Ordering per match is preserved for free: the producer keys by
  `matchId`, so all events for one match land on the same partition and
  are applied in order, while different matches process in parallel.

**What it costs:**

- No read-your-writes from the write endpoint. A client that `POST`s a
  goal and immediately `GET`s the score may see the pre-goal score for
  however long the consumer takes to catch up. Every caller of
  `/matches/{id}/events` has to be built around eventual consistency, not
  just told about it in a docstring.
- Two failure domains instead of one. A write can fail at publish time
  (producer can't reach Kafka → the `POST` itself fails) or at apply time
  (the consumer fails after the `202` was already returned → the client
  has no way to find out short of polling and noticing the event never
  shows up, or inspecting the DLQ as an operator). `docs/api-examples.md`
  and the README call out the `202` semantics, but there's no client-facing
  way yet to ask "did event X actually get applied, or is it dead
  lettered?" - the DLQ is operator-visible only.
- ~~`MatchEventProducer.send` is fire-and-forget~~ **Resolved**: `publishEvent`
  no longer calls `MatchEventProducer.send` directly. It writes an
  `OutboxEvent` row (`outbox_events`, status `PENDING`) in the same local
  transaction as its validation; `OutboxRelayPublisher` polls that table on
  a schedule (`app.outbox.poll-interval-ms`) and is now the only caller of
  `MatchEventProducer.send`. A publish failure there increments the row's
  attempt count and leaves it `PENDING` for the next poll, up to
  `app.outbox.max-attempts` before it's marked `FAILED` - same
  retry-then-give-up shape as the consumer-side dead letter topic. A crash
  or a transient Kafka outage right after the `202` now delays the event
  instead of silently dropping it. `outbox.backlog` (tags
  `status=pending`/`status=failed`) on `/actuator/prometheus` makes a
  stalled relay or a row that exceeded the retry budget visible without
  querying the table directly.
  This doesn't remove the second failure domain below (apply-time
  failures are still only operator-visible via the DLQ) and it adds a new
  one of its own: the relay poll interval is extra publish latency on top
  of the request/Kafka latency, and a relay that's stuck (not crashed, just
  not polling) grows `outbox.backlog{status="pending"}` without raising any
  alarm on its own - it has to actually be watched.

## Alternatives considered

- **Synchronous write-through**: simpler to reason about (one transaction,
  one failure mode, immediate read-your-writes) but couples request
  latency directly to lock contention on `Score`, and gives the service no
  natural backpressure signal under a burst of events for the same match -
  requests just start timing out instead of a visible, bounded queue.
  Rejected because handling bursts of events per match (the actual traffic
  shape this service is built for) was the whole point of the exercise.
- **Full CQRS with a separate read model**: a materialized/denormalized
  read store (or even just a cache) updated by the same consumer, so reads
  don't hit the same tables as the eventual-consistency writes. Explicitly
  out of scope for now - `ROADMAP.md`'s "Redis-backed score cache for hot
  matches" is the scoped-down version of this that's actually worth doing
  once there's a real read-latency problem to point at.

## Related

- `README.md` → "Architecture" (the ASCII diagram this ADR explains) and
  "Design decisions worth calling out".
- `docs/api-examples.md` → the `202 Accepted` response shown for
  `POST /matches/{id}/events`.
- `ROADMAP.md` → "Transactional outbox pattern for the producer side" (done -
  `OutboxEvent`/`OutboxRelayPublisher`) and "Redis-backed score cache for
  hot matches" (both follow directly from the trade-offs above).
