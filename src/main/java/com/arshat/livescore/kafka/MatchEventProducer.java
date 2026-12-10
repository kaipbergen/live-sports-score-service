package com.arshat.livescore.kafka;

import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.logging.CorrelationIdContext;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Component
public class MatchEventProducer {

    private static final Logger log = LoggerFactory.getLogger(MatchEventProducer.class);

    private final KafkaTemplate<String, MatchEventMessage> kafkaTemplate;
    private final String topic;

    public MatchEventProducer(KafkaTemplate<String, MatchEventMessage> kafkaTemplate,
                              @Value("${app.kafka.match-events-topic}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    /**
     * Publishes the event keyed by matchId: all events of one match land in the
     * same partition, so Kafka preserves their order for the consumer.
     *
     * The request's correlation id (if any) rides along as a raw Kafka header,
     * so MatchEventConsumer can restore it into the MDC and tie its processing
     * logs - possibly emitted much later, on a different thread - back to the
     * HTTP request that produced the event.
     *
     * Returns the send future so OutboxRelayPublisher (the only caller) can
     * wait on it to decide whether to mark the outbox row sent or retry it.
     */
    public CompletableFuture<SendResult<String, MatchEventMessage>> send(MatchEventMessage message) {
        String correlationId = MDC.get(CorrelationIdContext.MDC_KEY);
        List<Header> headers = correlationId == null
                ? List.of()
                : List.of(new RecordHeader(CorrelationIdContext.KAFKA_HEADER,
                        correlationId.getBytes(StandardCharsets.UTF_8)));

        ProducerRecord<String, MatchEventMessage> record = new ProducerRecord<>(
                topic, null, message.matchId().toString(), message, headers);

        return kafkaTemplate.send(record)
                .whenComplete((result, ex) -> {
                    if (correlationId != null) {
                        MDC.put(CorrelationIdContext.MDC_KEY, correlationId);
                    }
                    try {
                        if (ex != null) {
                            log.error("Failed to publish event {} for match {}",
                                    message.eventId(), message.matchId(), ex);
                        } else {
                            log.info("Published event {} for match {} to {}-{}@{}",
                                    message.eventId(), message.matchId(),
                                    result.getRecordMetadata().topic(),
                                    result.getRecordMetadata().partition(),
                                    result.getRecordMetadata().offset());
                        }
                    } finally {
                        MDC.remove(CorrelationIdContext.MDC_KEY);
                    }
                });
    }
}
