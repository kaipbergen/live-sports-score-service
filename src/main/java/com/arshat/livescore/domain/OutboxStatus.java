package com.arshat.livescore.domain;

public enum OutboxStatus {
    /** Written, not yet (successfully) published to Kafka. */
    PENDING,
    /** Published to Kafka; terminal. */
    SENT,
    /** Exceeded the configured retry budget; terminal, needs operator attention. */
    FAILED
}
