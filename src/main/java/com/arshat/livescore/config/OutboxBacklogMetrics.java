package com.arshat.livescore.config;

import com.arshat.livescore.domain.OutboxStatus;
import com.arshat.livescore.repository.OutboxEventRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Exposes outbox_events row counts by status as "outbox.backlog" on
 * /actuator/metrics (and /actuator/prometheus), tagged "status=pending" /
 * "status=failed". A growing "pending" count means OutboxRelayPublisher is
 * falling behind or Kafka is unreachable; any "failed" count at all means an
 * event exceeded app.outbox.max-attempts and needs operator attention -
 * neither is otherwise visible without querying the table directly.
 */
@Component
public class OutboxBacklogMetrics {

    private final OutboxEventRepository outboxEventRepository;

    public OutboxBacklogMetrics(OutboxEventRepository outboxEventRepository, MeterRegistry registry) {
        this.outboxEventRepository = outboxEventRepository;
        Gauge.builder("outbox.backlog", this, m -> m.count(OutboxStatus.PENDING))
                .description("Outbox rows not yet published to Kafka")
                .tag("status", "pending")
                .register(registry);
        Gauge.builder("outbox.backlog", this, m -> m.count(OutboxStatus.FAILED))
                .description("Outbox rows that exceeded the retry budget and need operator attention")
                .tag("status", "failed")
                .register(registry);
    }

    double count(OutboxStatus status) {
        return outboxEventRepository.countByStatus(status);
    }
}
