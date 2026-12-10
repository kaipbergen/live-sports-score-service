package com.arshat.livescore.kafka;

import com.arshat.livescore.domain.OutboxEvent;
import com.arshat.livescore.domain.OutboxStatus;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Polls outbox_events for PENDING rows and publishes them to Kafka via
 * MatchEventProducer, closing the gap documented in
 * docs/adr/0001-async-write-cqrs-lite.md: MatchService.publishEvent commits
 * the event durably before this ever runs, so a publish failure here is
 * retried on the next poll instead of silently dropped after the caller's
 * 202.
 */
@Component
public class OutboxRelayPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayPublisher.class);
    private static final int BATCH_SIZE = 50;

    private final OutboxEventRepository outboxEventRepository;
    private final MatchEventProducer producer;
    private final ObjectMapper objectMapper;
    private final int maxAttempts;
    private final long publishTimeoutMs;

    public OutboxRelayPublisher(OutboxEventRepository outboxEventRepository,
                                MatchEventProducer producer,
                                ObjectMapper objectMapper,
                                @Value("${app.outbox.max-attempts}") int maxAttempts,
                                @Value("${app.outbox.publish-timeout-ms}") long publishTimeoutMs) {
        this.outboxEventRepository = outboxEventRepository;
        this.producer = producer;
        this.objectMapper = objectMapper;
        this.maxAttempts = maxAttempts;
        this.publishTimeoutMs = publishTimeoutMs;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms}")
    public void relay() {
        List<OutboxEvent> pending = outboxEventRepository.findByStatusOrderByCreatedAtAsc(
                OutboxStatus.PENDING, PageRequest.of(0, BATCH_SIZE));
        for (OutboxEvent event : pending) {
            publish(event);
        }
    }

    /**
     * Each row is published and saved individually (not batched into one
     * transaction) so one bad row in the batch - a failed publish, a
     * malformed payload - doesn't hold up or roll back the rest.
     */
    void publish(OutboxEvent event) {
        try {
            MatchEventMessage message = objectMapper.readValue(event.getPayload(), MatchEventMessage.class);
            producer.send(message).get(publishTimeoutMs, TimeUnit.MILLISECONDS);
            event.markSent();
        } catch (Exception e) {
            event.recordFailure(e.toString());
            if (event.getAttempts() >= maxAttempts) {
                event.markFailed();
                log.error("Outbox event {} (match {}) exceeded {} publish attempts, giving up: {}",
                        event.getId(), event.getMatchId(), maxAttempts, e.toString());
            } else {
                log.warn("Outbox event {} (match {}) publish attempt {} failed, will retry: {}",
                        event.getId(), event.getMatchId(), event.getAttempts(), e.toString());
            }
        } finally {
            outboxEventRepository.save(event);
        }
    }
}
