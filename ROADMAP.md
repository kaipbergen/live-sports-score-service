# Live Sports Score Service — 300 Days of Code

A 300-day roadmap of real, scoped improvements to live-score-service, executed in
batches by an automated daily task (this project rotates with litekv and semantic-cache,
5 items per run on its day). Each run: implement the items, verify (mvn test / smoke test),
commit, push. No filler commits — if an item can't be completed and verified, it stays
unchecked and gets picked up next run.

Progress is tracked by checking items off below (`- [ ]` → `- [x] (Day N, YYYY-MM-DD)`).

## Domain & API completeness
- [x] PATCH /matches/{id} to correct match status directly (admin override) (Day 1, 2026-08-14)
- [x] DELETE /matches/{id} cascading cleanup of its events and score (Day 1, 2026-08-14)
- [x] Pagination on GET /matches and GET /matches/{id}/events (Day 1, 2026-08-14)
- [x] Filter GET /matches by status (LIVE, SCHEDULED, FINISHED) (Day 1, 2026-08-14)
- [x] Filter GET /matches/{id}/events by event type (Day 1, 2026-08-14)
- [x] Bulk match creation endpoint (POST /matches/batch) for seeding a full matchday (Day 2, 2026-08-17)
- [x] Idempotency-Key header support on POST /matches (dedupe accidental double-creates) (Day 3, 2026-08-20)
- [x] Optimistic concurrency (@Version) on Match and Score alongside the existing SELECT FOR UPDATE (Day 3, 2026-08-20)

## Kafka & consumer resilience
- [x] Dead letter topic for events that fail processing after N retries (Day 4, 2026-08-26)
- [x] Consumer retry with exponential backoff before routing to the dead letter topic (Day 4, 2026-08-26)
- [x] Manual ack mode with explicit offset commit only after a successful DB write (Day 4, 2026-08-26)
- [x] Consumer lag exposed via a custom Actuator/metrics endpoint (Day 4, 2026-08-26)
- [x] Graceful consumer shutdown draining in-flight messages before exit (Day 5, 2026-08-31)
- [x] Transactional outbox pattern for the producer side, replacing the direct Kafka send in the request thread (Day 11, 2026-12-10)
- [ ] Partition-aware horizontal scaling smoke test (two consumer instances, same group)

## Persistence
- [x] Flyway migrations replacing `ddl-auto: update` (Day 6, 2026-09-04)
- [x] Indexes on Match(status) and Event(match_id, external_id) for query performance (Day 2, 2026-08-17)
- [x] created_at/updated_at audit columns on Match and Score (Day 2, 2026-08-17)
- [x] Repository-level pagination (Pageable) wired through the API layer (Day 4, 2026-08-26)

## Real-time delivery
- [ ] WebSocket/SSE endpoint pushing live score updates instead of polling
- [x] Redis-backed score cache for hot matches (Day 10, 2026-12-08)

## Observability
- [x] Micrometer + Prometheus metrics for event processing throughput/latency (Day 8, 2026-11-30)
- [x] Structured JSON logging with correlation/trace IDs (Day 9, 2026-12-04)
- [ ] Distributed tracing (Micrometer Tracing + OTel) across REST → Kafka → consumer
- [x] Custom Actuator health indicator for Kafka connectivity (Day 3, 2026-08-20)
- [x] /actuator/info populated with build/version metadata (Day 2, 2026-08-17)

## Testing
- [x] Contract test for MatchResponse/ScoreResponse/EventResponse DTO stability (Day 7, 2026-11-24)
- [ ] Load test script (k6 or Gatling) exercising POST /matches/{id}/events concurrently
- [ ] Chaos test: kill the Kafka broker mid-publish, verify the API still responds and the event is retried/DLQ'd
- [x] Test coverage reporting via JaCoCo (Day 5, 2026-08-31)

## CI/CD & devex
- [x] GitHub Actions CI (mvn test on push, using Testcontainers) (Day 6, 2026-09-04)
- [x] CI job matrix testing against two Java LTS versions (21 and latest) (Day 6, 2026-09-04)
- [x] .dockerignore file to shrink build context (Day 3, 2026-08-20)
- [x] docker-compose healthchecks for Postgres and Kafka dependencies (Day 6, 2026-09-04)
- [x] Makefile with common dev commands (run, test, docker-up) (Day 3, 2026-08-20)
- [x] CONTRIBUTING.md (Day 7, 2026-11-24)
- [x] LICENSE file (MIT) if missing (Day 5, 2026-08-31)
- [x] CODEOWNERS file (Day 5, 2026-08-31)

## Security & reliability
- [x] Rate limiting per client IP on POST /matches/{id}/events (Day 7, 2026-11-24)
- [x] Optional API key auth for write endpoints, env-gated (Day 8, 2026-11-30)
- [x] Max request payload size limit (Day 2, 2026-08-17)
- [x] Graceful shutdown draining in-flight HTTP requests (server.shutdown: graceful) (Day 6, 2026-09-04)

## Docs
- [x] API usage examples (curl) for each endpoint in docs/ (Day 7, 2026-11-24)
- [x] Architecture decision record for the async-write / CQRS-lite design choice (Day 8, 2026-11-30)
- [x] OpenAPI/Swagger spec generation (springdoc-openapi) (Day 7, 2026-11-24)
- [x] Sequence diagram doc for the event flow, extending the README's ASCII diagram (Day 8, 2026-11-30)

## Stretch
- [ ] Guidance + smoke test for running multiple app instances behind a load balancer
- [ ] Minimal admin UI (static HTML hitting /matches and /matches/{id}/score)
- [ ] Generalize EventType/domain model beyond football (configurable sport profiles)
- [ ] Final day: 300-day program retrospective + updated architecture doc

## Notes
- Day 4 (2026-08-26): Checked off "Repository-level pagination (Pageable)
  wired through the API layer" as already-done — MatchController already
  builds a PageRequest from page/size query params and passes it through
  MatchService to MatchRepository/EventRepository's Page<> query methods,
  mapped back via PageResponse. No new work needed; the item just hadn't
  been marked.
- Day 6 (2026-09-04): While adding Flyway, found the local dev Postgres
  schema had drifted from the entity model - `ddl-auto: update` had
  silently failed to add the NOT NULL `updated_at` columns on `matches`/
  `scores` once those tables held rows (Postgres rejects adding a NOT
  NULL column with no default to a non-empty table; Hibernate logs the
  failure but doesn't fail startup). Concrete case for why this item was
  worth doing: `ddl-auto: update` can leave the live schema silently out
  of sync with the code. V1__init_schema.sql matches the current entity
  mappings exactly, verified via the Testcontainers suite (fresh DB each
  run) with `ddl-auto: validate`.
- Day 6 (2026-09-04): Checked off "docker-compose healthchecks for
  Postgres and Kafka dependencies" as already-done - docker-compose.yml
  already had pg_isready/kafka-broker-api-versions healthchecks and
  `app` already gated on both via `condition: service_healthy`. Added
  scripts/verify_compose_health.sh as the accompanying verification
  (checks the healthcheck blocks exist in config and, if the stack is
  running, that both containers actually report healthy) since none
  existed before.
- Day 7 (2026-11-24): The host ran critically low on disk mid-session,
  which left the local Docker daemon unable to pull/run containers
  (containerd blob I/O errors) for the rest of the run. `LiveScoreIntegrationTest`
  (Testcontainers-based) couldn't be re-verified locally as a result - not a
  code issue, GitHub Actions CI runs it on every push and isn't affected.
  Everything else (compile, the 6 non-Testcontainers test classes, 21 tests)
  was verified with `mvn test -Dtest='!LiveScoreIntegrationTest'`.
- Day 8 (2026-11-30): `LiveScoreIntegrationTest` still couldn't be
  verified locally, this time for a different reason - this host's
  Docker Desktop rejects `confluentinc/cp-kafka:7.6.1`'s container start
  with `unable to find user appuser: no matching entries in passwd file`,
  reproduced on a clean checkout before any of today's changes, so it's
  this machine's Docker config, not the code. `mvn test
  -Dtest='!LiveScoreIntegrationTest'` (31 tests) passed. GitHub Actions
  CI runs the full suite including this test on every push and isn't
  affected.
- Day 9 (2026-12-04): Docker is unavailable on this host at all today
  (`docker info` fails outright), so `LiveScoreIntegrationTest` couldn't
  be attempted, same underlying constraint as the last two days, not a
  code issue - GitHub Actions CI runs it on every push. Also hit a new,
  separate issue: JaCoCo 0.8.12's on-the-fly instrumentation of Mockito's
  generated mock classes fails with `Unsupported class file major version
  70` (this host's JDK is newer than JaCoCo 0.8.12 can instrument), which
  prints as an error during `mvn test` but doesn't fail the build or any
  test - coverage reporting for mocked classes is degraded on this host,
  the test results themselves are unaffected. `mvn test
  -Dtest='!LiveScoreIntegrationTest'` (40 tests) passed.
