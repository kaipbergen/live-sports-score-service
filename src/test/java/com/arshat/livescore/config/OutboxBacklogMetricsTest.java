package com.arshat.livescore.config;

import com.arshat.livescore.domain.OutboxStatus;
import com.arshat.livescore.repository.OutboxEventRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxBacklogMetricsTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Test
    void gaugesReflectLiveRepositoryCountsByStatus() {
        when(outboxEventRepository.countByStatus(OutboxStatus.PENDING)).thenReturn(3L, 5L);
        when(outboxEventRepository.countByStatus(OutboxStatus.FAILED)).thenReturn(0L, 1L);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        new OutboxBacklogMetrics(outboxEventRepository, registry);

        assertThat(registry.get("outbox.backlog").tag("status", "pending").gauge().value()).isEqualTo(3.0);
        assertThat(registry.get("outbox.backlog").tag("status", "failed").gauge().value()).isEqualTo(0.0);

        // Gauges read through to the repository on every scrape, not a snapshot
        // taken at registration time.
        assertThat(registry.get("outbox.backlog").tag("status", "pending").gauge().value()).isEqualTo(5.0);
        assertThat(registry.get("outbox.backlog").tag("status", "failed").gauge().value()).isEqualTo(1.0);
    }
}
