# Event flow: sequence diagram

The README's ASCII diagram shows the components; this shows the same flow
over time, including the two paths a client doesn't see from the happy-path
diagram alone: a redelivered (duplicate) event being skipped, and a
record that exhausts its retries and goes to the dead letter topic. See
[`docs/adr/0001-async-write-cqrs-lite.md`](adr/0001-async-write-cqrs-lite.md)
for why the flow is shaped this way.

```mermaid
sequenceDiagram
    actor Client
    participant API as MatchController
    participant Svc as MatchService
    participant Prod as MatchEventProducer
    participant Topic as Kafka: match-events
    participant Cons as MatchEventConsumer
    participant Proc as MatchEventProcessor
    participant DB as PostgreSQL

    Client->>API: POST /matches/{id}/events
    API->>Svc: publishEvent(matchId, request)
    Svc->>Svc: validate (match not FINISHED,<br/>team required for GOAL)
    Svc->>Svc: assign eventId = UUID.randomUUID()
    Svc->>Prod: send(message)
    Prod-->>Topic: publish, key = matchId
    Note right of Prod: fire-and-forget: publish failures<br/>are only logged, not surfaced here
    Svc-->>API: eventId
    API-->>Client: 202 Accepted {eventId}

    Note over Topic,Cons: ... some time later, same or next poll ...

    Topic->>Cons: deliver message
    Cons->>Proc: process(message)
    activate Proc
    Proc->>DB: existsByExternalId(eventId)?

    alt not yet processed
        Proc->>DB: INSERT Event
        alt type == GOAL
            Proc->>DB: SELECT Score FOR UPDATE
            Proc->>DB: UPDATE Score (goals++)
        else type == MATCH_STARTED / MATCH_FINISHED
            Proc->>DB: UPDATE Match.status
        else card / substitution
            Note right of Proc: recorded as an Event only
        end
        Proc-->>Cons: outcome = applied
    else duplicate (at-least-once redelivery)
        Proc-->>Cons: outcome = skipped (no-op)
    end
    deactivate Proc

    Cons->>Topic: acknowledge (manual_immediate,<br/>only after Proc returns normally)

    Client->>API: GET /matches/{id}/score (poll)
    API->>Svc: getScore(matchId)
    Svc->>DB: SELECT
    DB-->>Client: current score (now reflects the event,<br/>once the consumer has caught up)
```

## When processing fails

```mermaid
sequenceDiagram
    participant Topic as Kafka: match-events
    participant Cons as MatchEventConsumer
    participant Proc as MatchEventProcessor
    participant EH as DefaultErrorHandler<br/>(KafkaErrorHandlingConfig)
    participant DLT as Kafka: match-events-dlt

    Topic->>Cons: deliver message
    Cons->>Proc: process(message)
    Proc--xCons: throws (e.g. transient DB error)
    Note right of Cons: not acknowledged -<br/>offset is NOT committed
    Cons->>EH: record passed to error handler
    EH->>Proc: retry attempt 2 (after initial-backoff-ms)
    Proc--xEH: throws again
    EH->>Proc: retry attempt 3 (backoff x multiplier, capped at max-backoff-ms)
    Proc--xEH: throws again
    Note right of EH: max-attempts reached (consumer-retry.max-attempts)
    EH->>DLT: DeadLetterPublishingRecoverer publishes to match-events-dlt
    Note right of DLT: operator-visible only today -<br/>no client-facing "did my event land?" check yet
```
