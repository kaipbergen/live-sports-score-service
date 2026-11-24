# Contributing

This is a personal learning/portfolio project, but issues and PRs are welcome
if something's broken or you see a genuine improvement.

## Getting set up

```bash
docker compose up -d postgres zookeeper kafka
DB_PORT=55432 mvn spring-boot:run   # see README for why DB_PORT is overridden
```

or run the whole stack, app included, via `docker compose up --build -d`.
`make` wraps the common commands (`make build`, `make test`, `make run`,
`make docker-up`, `make demo`) - see the `Makefile`.

## Before opening a PR

- `mvn test` must pass. It runs the full suite including
  `LiveScoreIntegrationTest`, which spins up real Postgres/Kafka via
  Testcontainers, so you need a working Docker daemon locally (the same CI
  job runs on GitHub Actions - see `.github/workflows/`).
- Keep changes scoped to one logical change per PR/commit, same as the
  project's own commit history: a fix, then its test, then a related
  feature, not a grab-bag of unrelated edits.
- Match the existing style: records for DTOs, constructor injection, no
  field injection, `open-in-view: false`. New schema changes go through a
  Flyway migration (`src/main/resources/db/migration/`), not
  `ddl-auto: update`.
- Add or update tests for behavior changes. Unit tests (Mockito) for
  isolated logic, the Testcontainers integration test for anything that
  needs to prove out the real REST -> Kafka -> consumer -> DB path.
- Update `README.md` / `docs/api-examples.md` if you change the API surface,
  and check off (or add) the relevant line in `ROADMAP.md` if the change
  maps to an item there.

## Picking something to work on

`ROADMAP.md` tracks the backlog of scoped, not-yet-done improvements - that's
the best place to find something worth doing rather than opening with a new
idea from scratch.
