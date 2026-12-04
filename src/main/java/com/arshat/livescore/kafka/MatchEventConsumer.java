package com.arshat.livescore.kafka;

import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.logging.CorrelationIdContext;
import com.arshat.livescore.service.MatchEventProcessor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class MatchEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(MatchEventConsumer.class);

    private final MatchEventProcessor processor;

    public MatchEventConsumer(MatchEventProcessor processor) {
        this.processor = processor;
    }

    @KafkaListener(topics = "${app.kafka.match-events-topic}")
    public void onMatchEvent(ConsumerRecord<String, MatchEventMessage> record, Acknowledgment acknowledgment) {
        String correlationId = headerValue(record, CorrelationIdContext.KAFKA_HEADER);
        if (correlationId != null) {
            MDC.put(CorrelationIdContext.MDC_KEY, correlationId);
        }
        try {
            MatchEventMessage message = record.value();
            log.info("Consumed event {} ({}) for match {}",
                    message.eventId(), message.type(), message.matchId());
            processor.process(message);
            acknowledgment.acknowledge();
        } finally {
            MDC.remove(CorrelationIdContext.MDC_KEY);
        }
    }

    private static String headerValue(ConsumerRecord<?, ?> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
