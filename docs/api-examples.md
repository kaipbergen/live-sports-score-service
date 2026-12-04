# API usage examples

All examples assume the stack is running locally (`docker compose up --build -d`)
and the API is reachable at `http://localhost:8080`. See `scripts/demo.sh` for
these calls chained together into one full match scenario.

An interactive, always-up-to-date version of this reference is also served by
the app itself once it's running: Swagger UI at `/swagger-ui.html`, raw OpenAPI
JSON at `/v3/api-docs`.

If `API_KEY_AUTH_ENABLED=true` is set (off by default), every POST/PATCH/PUT/DELETE
under `/matches` also requires an `X-API-Key: <API_KEY value>` header, or the call
gets a `401`. Add `-H 'X-API-Key: ...'` to the write examples below when that's on.

Every response carries an `X-Correlation-Id` header - either the one you sent in
on the request, or a generated UUID if you didn't send one. It shows up in every
server log line for that request (and, for `POST /matches/{id}/events`, in the
consumer's processing logs too, once the event reaches Kafka) and in the body of
any error response, so you can hand a support request a single id instead of a
timestamp:

```bash
curl -s -X POST http://localhost:8080/matches \
  -H 'Content-Type: application/json' \
  -H 'X-Correlation-Id: my-own-trace-id' \
  -d '{"homeTeam": "Zenit", "awayTeam": "CSKA", "startTime": "2026-07-20T18:00:00Z"}'
```

## Create a match

```bash
curl -s -X POST http://localhost:8080/matches \
  -H 'Content-Type: application/json' \
  -d '{"homeTeam": "Zenit", "awayTeam": "CSKA", "startTime": "2026-07-20T18:00:00Z"}'
```

Send an `Idempotency-Key` header to make retries of this call safe - a repeat
with the same key returns the original match (`200 OK`) instead of creating a
duplicate (`201 Created` the first time):

```bash
curl -s -X POST http://localhost:8080/matches \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 2f3e4c1a-...' \
  -d '{"homeTeam": "Zenit", "awayTeam": "CSKA", "startTime": "2026-07-20T18:00:00Z"}'
```

## Create matches in bulk (seed a matchday)

```bash
curl -s -X POST http://localhost:8080/matches/batch \
  -H 'Content-Type: application/json' \
  -d '{
    "matches": [
      {"homeTeam": "Zenit", "awayTeam": "CSKA", "startTime": "2026-07-20T18:00:00Z"},
      {"homeTeam": "Spartak", "awayTeam": "Dynamo", "startTime": "2026-07-20T20:30:00Z"}
    ]
  }'
```

## List matches

```bash
curl -s http://localhost:8080/matches
curl -s 'http://localhost:8080/matches?status=LIVE&page=0&size=20'
```

## Get a single match

```bash
curl -s http://localhost:8080/matches/1
```

## Correct a match's status (admin override)

```bash
curl -s -X PATCH http://localhost:8080/matches/1 \
  -H 'Content-Type: application/json' \
  -d '{"status": "FINISHED"}'
```

## Delete a match (cascades its events and score)

```bash
curl -s -X DELETE http://localhost:8080/matches/1 -o /dev/null -w '%{http_code}\n'
```

## Publish a match event

Events are published asynchronously - the call returns `202 Accepted` with the
server-assigned event id as soon as the message lands on Kafka; the score/event
feed below reflect it once the consumer has processed it (usually
single-digit milliseconds, see `GET /matches/{id}/events` to confirm).

```bash
curl -s -X POST http://localhost:8080/matches/1/events \
  -H 'Content-Type: application/json' \
  -d '{"type": "GOAL", "team": "HOME", "player": "Ivanov", "minute": 12}'
```

Valid `type` values: `MATCH_STARTED`, `MATCH_FINISHED`, `GOAL`, `YELLOW_CARD`,
`RED_CARD`, `SUBSTITUTION`. `team` is `HOME` or `AWAY` (omit for
match-level events like `MATCH_STARTED`).

This endpoint is rate-limited per client IP (default: 20 requests burst, 5/s
sustained - see `app.security.rate-limit.*`); exceeding it returns `429 Too
Many Requests` with a `Retry-After` header.

## Get the current score

```bash
curl -s http://localhost:8080/matches/1/score
```

## Get the event feed

```bash
curl -s http://localhost:8080/matches/1/events
curl -s 'http://localhost:8080/matches/1/events?type=GOAL&page=0&size=20'
```
