package com.arshat.livescore.config;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Exposes total consumer group lag (sum of end-offset minus committed-offset
 * across all partitions of the match-events topic) as
 * "kafka.consumer.lag" on /actuator/metrics. Computed on demand rather than on
 * a schedule, since it's only read when something (an operator or a scrape) asks.
 */
@Component
public class ConsumerLagMetrics {

    private static final Logger log = LoggerFactory.getLogger(ConsumerLagMetrics.class);

    private final String bootstrapServers;
    private final String groupId;
    private final String topic;

    public ConsumerLagMetrics(
            MeterRegistry registry,
            @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers,
            @Value("${spring.kafka.consumer.group-id}") String groupId,
            @Value("${app.kafka.match-events-topic}") String topic) {
        this.bootstrapServers = bootstrapServers;
        this.groupId = groupId;
        this.topic = topic;
        Gauge.builder("kafka.consumer.lag", this, ConsumerLagMetrics::currentLag)
                .description("Total lag across partitions of " + topic + " for group " + groupId)
                .register(registry);
    }

    double currentLag() {
        Map<String, Object> config = Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 3000);
        try (AdminClient admin = AdminClient.create(config)) {
            Map<TopicPartition, OffsetAndMetadata> committed = admin.listConsumerGroupOffsets(groupId)
                    .partitionsToOffsetAndMetadata().get(5, TimeUnit.SECONDS)
                    .entrySet().stream()
                    .filter(e -> e.getKey().topic().equals(topic))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

            if (committed.isEmpty()) {
                return 0.0;
            }

            Map<TopicPartition, OffsetSpec> endOffsetSpecs = committed.keySet().stream()
                    .collect(Collectors.toMap(tp -> tp, tp -> OffsetSpec.latest()));
            Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> endOffsets =
                    admin.listOffsets(endOffsetSpecs).all().get(5, TimeUnit.SECONDS);

            long lag = 0;
            for (Map.Entry<TopicPartition, OffsetAndMetadata> entry : committed.entrySet()) {
                long end = endOffsets.get(entry.getKey()).offset();
                lag += Math.max(0, end - entry.getValue().offset());
            }
            return lag;
        } catch (Exception e) {
            log.warn("Failed to compute consumer lag for group {}: {}", groupId, e.toString());
            return -1.0;
        }
    }
}
