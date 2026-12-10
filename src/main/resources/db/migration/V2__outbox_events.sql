CREATE TABLE outbox_events (
    id          UUID PRIMARY KEY,
    match_id    BIGINT NOT NULL,
    payload     TEXT NOT NULL,
    status      VARCHAR(255) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts    INTEGER NOT NULL DEFAULT 0,
    last_error  VARCHAR(1000),
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

-- The relay polls PENDING rows oldest-first; this index backs that query
-- (and keeps it cheap once SENT rows pile up).
CREATE INDEX idx_outbox_status_created ON outbox_events (status, created_at);
