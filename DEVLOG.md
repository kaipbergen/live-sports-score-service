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
