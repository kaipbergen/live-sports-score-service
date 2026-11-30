# Dev log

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
