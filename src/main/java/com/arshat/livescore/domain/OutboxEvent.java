package com.arshat.livescore.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * A match event written transactionally alongside its validation, waiting to
 * be relayed to Kafka by {@code OutboxRelayPublisher}. {@code id} is the same
 * UUID as the {@code MatchEventMessage}'s {@code eventId} - the outbox write
 * and the eventual publish describe the same logical event.
 */
@Entity
@Table(name = "outbox_events", indexes = @Index(name = "idx_outbox_status_created", columnList = "status, created_at"))
public class OutboxEvent {

    @Id
    private UUID id;

    @Column(name = "match_id", nullable = false)
    private Long matchId;

    @Column(nullable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OutboxStatus status = OutboxStatus.PENDING;

    @Column(nullable = false)
    private int attempts = 0;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected OutboxEvent() {
        // for JPA
    }

    public OutboxEvent(UUID id, Long matchId, String payload) {
        this.id = id;
        this.matchId = matchId;
        this.payload = payload;
    }

    public UUID getId() {
        return id;
    }

    public Long getMatchId() {
        return matchId;
    }

    public String getPayload() {
        return payload;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void markSent() {
        this.status = OutboxStatus.SENT;
        this.lastError = null;
    }

    /** Records a failed publish attempt; the row stays PENDING so the relay retries it. */
    public void recordFailure(String error) {
        this.attempts++;
        this.lastError = error;
    }

    public void markFailed() {
        this.status = OutboxStatus.FAILED;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
