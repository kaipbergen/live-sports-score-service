# Dev log

## 2026-12-04

Picked up the top "ideas for next time" item from last session: structured
JSON logging with correlation/trace IDs (`ROADMAP.md` Observability).

- **Structured JSON logging** - `logback-spring.xml` + `logstash-logback-encoder`
  switch console output to one JSON object per line (timestamp, level, logger,
  message, thread, MDC), so logs are queryable in whatever aggregator reads
  stdout instead of needing a regex over plain text.
- **Correlation id, end to end** - `CorrelationIdFilter` tags every HTTP
  request with an `X-Correlation-Id` (the caller's, or a generated UUID),
  puts it in the MDC so it's on every log line for the request, and echoes
  it back in the response header. `MatchEventProducer` reads it off the MDC
  and attaches it to the outgoing Kafka record as a raw header;
  `MatchEventConsumer` restores it into the MDC before processing, so a
  `match.events.processing` "failed" sample (added Day 8) can finally be
  traced back to the request that produced it - the concrete gap flagged
  as the motivation for this item.
- **Correlation id on error responses** - `GlobalExceptionHandler` includes
  it in the JSON error body when one is in scope, so a caller reporting a
  problem can hand back one id instead of a timestamp to grep for.

### Environment notes

- Docker is unavailable on this host today (`docker info` fails outright),
  so `LiveScoreIntegrationTest` (Testcontainers) couldn't be attempted -
  same underlying constraint as the last two sessions, not a code issue;
  GitHub Actions CI runs it on every push. This also ruled out anything
  requiring a running stack (a k6/load-test script couldn't have been
  verified either, so it wasn't added this session - would rather leave it
  for a day this host can actually run one).
- New, separate issue: JaCoCo 0.8.12's on-the-fly instrumentation of
  Mockito's generated mock classes fails with `Unsupported class file major
  version 70` on this host's JDK. It prints as an error during `mvn test`
  but doesn't fail the build or any test - coverage reporting for mocked
  classes is degraded locally, test results are unaffected.
- `mvn test -Dtest='!LiveScoreIntegrationTest'` passed all 40 tests (31
  before this session + 9 new: 3 for `CorrelationIdFilter`, 2 for the
  correlation-id header on `MatchEventProducer`, 2 more for
  `MatchEventConsumer`'s MDC restore/clear, 2 for the error-body addition).

### Ideas for next time

- Transactional outbox pattern for the producer side - still the biggest
  open item, and now has a second concrete argument for it: an outbox
  record could carry the correlation id itself, instead of relying on it
  surviving only in the MDC of the request thread between validation and
  the (currently fire-and-forget) `kafkaTemplate.send`.
- Once this host (or CI) can run a live stack, add the k6 load test script
  for `POST /matches/{id}/events` from the Testing section - couldn't
  verify it locally this time, so it wasn't added unverified.
- Re-run the full `mvn test` (with Testcontainers) once this host's Docker
  is back, to confirm the correlation id actually round-trips end-to-end
  through a real Kafka broker, not just in the unit tests.

## 2026-11-24

Picked up five scoped, unchecked items from `ROADMAP.md` (Day 7):

- **Rate limiting** - per-client-IP token bucket on `POST /matches/{id}/events`
  (`RateLimitFilter`), configurable, 429 + `Retry-After` when exceeded.
- **OpenAPI/Swagger** - added springdoc, so the API is now self-documenting at
  `/v3/api-docs` and `/swagger-ui.html`.
- **DTO contract test** - `DtoContractTest` pins the exact JSON shape of
  `MatchResponse`/`ScoreResponse`/`EventResponse`/`EventAcceptedResponse`/
  `PageResponse` so an accidental field rename/removal fails a test instead
  of shipping silently.
- **API usage docs** - `docs/api-examples.md`, one curl example per endpoint.
- **CONTRIBUTING.md** - setup, test expectations, style conventions for
  anyone other than me touching this.

### Environment note

The host ran critically low on disk space partway through the session,
which broke the local Docker daemon (containerd blob I/O errors) for the
rest of the run. `mvn test` (full suite, including the Testcontainers-based
`LiveScoreIntegrationTest`) couldn't be re-verified locally as a result -
this is a host/environment issue, not something introduced by these changes.
Everything else was verified: the project compiles clean, and
`mvn test -Dtest='!LiveScoreIntegrationTest'` passed all 6 non-Testcontainers
test classes (21 tests), including the two new ones added today. GitHub
Actions CI runs the full suite (including Testcontainers) on every push and
isn't affected by this machine's disk state.

### Ideas for next time

- Pick up the architecture decision record for the async-write/CQRS-lite
  design choice (`ROADMAP.md` Docs section) - would also be a natural place
  to link the new `docs/api-examples.md`.
- Micrometer + Prometheus metrics for event processing throughput/latency is
  the next Observability item and pairs naturally with the existing consumer
  lag metric.
- Re-run the full `mvn test` (with Testcontainers) once the host has disk
  headroom again, to confirm `openApiSpecIsExposed` and the rate limiter
  behave correctly end-to-end, not just in isolation.

## 2026-11-30

Picked up four scoped, unchecked items from `ROADMAP.md` (Day 8), following
up on last time's "ideas for next time":

- **API key auth** - `ApiKeyAuthFilter`, off by default
  (`API_KEY_AUTH_ENABLED`/`API_KEY` env vars), gates POST/PATCH/PUT/DELETE
  under `/matches` with an `X-API-Key` header when enabled. Fails fast at
  startup if enabled without a key configured, rather than locking out or
  waving through every request; key comparison is constant-time
  (`MessageDigest.isEqual`).
- **Event processing metrics** - `MatchEventProcessor.process` now records a
  `match.events.processing` Timer and `match.events.processed` Counter,
  tagged by event type and outcome (applied/skipped/failed), recorded in a
  `finally` so a thrown exception still counts instead of vanishing from the
  latency histogram. Added `micrometer-registry-prometheus` and exposed
  `/actuator/prometheus`, so this and the existing consumer-lag gauge are
  scrapable, not just readable one at a time.
- **ADR for the async-write/CQRS-lite design** -
  `docs/adr/0001-async-write-cqrs-lite.md`. Writing it down surfaced a real
  gap worth flagging: `MatchEventProducer.send` is fire-and-forget, so a
  publish failure after validation only ever gets logged - the caller
  already has its `202` by then. That's the concrete argument for the
  still-open transactional outbox item, not just a nice-to-have.
- **Sequence diagram** - `docs/sequence-diagram.md`, two Mermaid diagrams
  (happy path + redelivery, and the retry/DLQ failure path) extending the
  README's static component diagram with the same flow over time.

### Environment note

`LiveScoreIntegrationTest` (Testcontainers) couldn't be verified locally
again, for a new reason this time: this host's Docker Desktop rejects
`confluentinc/cp-kafka:7.6.1`'s container start with `unable to find user
appuser: no matching entries in passwd file`. Reproduced on a clean
checkout before touching any code, so it's this machine's Docker config,
not these changes. `mvn test -Dtest='!LiveScoreIntegrationTest'` passed
all 31 tests (22 before today + 9 new: 6 for `ApiKeyAuthFilter`, 3 for the
new processing metrics). GitHub Actions CI runs the full suite including
this test on every push and isn't affected by this machine's Docker state.

### Ideas for next time

- Transactional outbox pattern for the producer side (`ROADMAP.md` Kafka
  section) - now has a concrete, documented reason in the ADR, not just a
  checklist line.
- Structured JSON logging with correlation/trace IDs - the next
  Observability item, and would make the `match.events.processing` Timer's
  "failed" samples actually traceable back to a specific request/message.
- Re-run the full `mvn test` (with Testcontainers) once this host's Docker
  Desktop can start `confluentinc/cp-kafka:7.6.1` again, to confirm the new
  metrics and API key filter behave correctly end-to-end.

## 2026-12-10

Picked up the top "ideas for next time" item from two sessions back:
transactional outbox pattern for the producer side (`ROADMAP.md` Kafka &
consumer resilience), the concrete gap `docs/adr/0001-async-write-cqrs-lite.md`
had flagged but left open - `MatchEventProducer.send` was fire-and-forget,
so a publish failure after the request thread's validation was only ever
logged, with the caller's `202` already on the wire.

- **Outbox schema + persistence** - `outbox_events` (Flyway `V2`),
  `OutboxEvent`/`OutboxStatus`, `OutboxEventRepository`.
- **Publish goes through the outbox, not Kafka directly** -
  `MatchService.publishEvent` now writes a `PENDING` row in the same local
  transaction as its validation instead of calling the producer.
  `OutboxRelayPublisher` is the only remaining caller of
  `MatchEventProducer.send` (which now returns the send future instead of
  being void, so the relay can wait on it): success marks the row `SENT`,
  failure retries from the next poll up to `app.outbox.max-attempts`
  before the row is marked `FAILED` for an operator to look at - the same
  retry-then-give-up shape the consumer side already uses for its dead
  letter topic.
- **Outbox backlog gauge** - `OutboxBacklogMetrics` exposes
  `outbox.backlog` (tags `status=pending`/`status=failed`) on
  `/actuator/prometheus`, same "computed on demand" pattern as the
  existing `kafka.consumer.lag` gauge, so a stalled relay or a row that
  exceeded the retry budget doesn't require querying the table directly to
  notice.
- **Tests** - `MatchServiceTest` (outbox write: payload round-trips,
  validation still rejects a finished match / a team-less GOAL / an
  unknown match without touching the outbox) and
  `OutboxRelayPublisherTest` (publish → `SENT`, failure → retry while under
  the attempt budget, failure at the budget → `FAILED`).
- **Docs** - README architecture diagram and design-decisions list updated
  for the new publish path (and its stale "What I'd add next" section,
  which still listed three already-shipped items, cleaned up while I was
  in there); the ADR's open gap marked resolved, with its new cost (relay
  poll latency, a silently-growing backlog if nobody watches the gauge)
  written down instead of just declaring it fixed.

### Environment note

`LiveScoreIntegrationTest` (Testcontainers) still can't start
`confluentinc/cp-kafka:7.6.1` on this host ("unable to find user appuser:
no matching entries in passwd file") - the same issue noted on Day 8/9,
reproduced again on a clean checkout (stashing all of today's changes,
including the new untracked files) before touching any code, so it's this
machine's Docker config, not these changes. `mvn test
-Dtest='!LiveScoreIntegrationTest'` passed all 63 tests (54 before today +
9 new: 4 for `MatchServiceTest`, 4 for `OutboxRelayPublisherTest`, 1 for
`OutboxBacklogMetricsTest`). GitHub Actions CI runs the full suite
including this test on every push and isn't affected by this machine's
Docker state.

### Ideas for next time

- Distributed tracing (Micrometer Tracing + OTel) across REST → outbox →
  Kafka → consumer - the correlation id already threads through every hop
  by hand; proper spans would replace that with something queryable.
- `OutboxRelayPublisher` is single-instance-safe but not multi-instance-safe:
  two app instances would both poll the same `PENDING` rows with no
  locking between them. Not a problem today (one instance), but worth a
  `SELECT ... FOR UPDATE SKIP LOCKED`-style claim step before this service
  ever runs more than one replica.
- Day 10's Redis cache commit landed without a DEVLOG entry - noticed
  while reading back through this file for context; not re-litigating it
  now, just flagging the gap for whoever's doing the next retrospective
  pass.
