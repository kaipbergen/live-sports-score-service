package com.arshat.livescore.kafka;

import com.arshat.livescore.domain.EventType;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.logging.CorrelationIdContext;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MatchEventProducerTest {

    @Mock
    private KafkaTemplate<String, MatchEventMessage> kafkaTemplate;

    private final MatchEventMessage message = new MatchEventMessage(
            UUID.randomUUID(), 42L, EventType.GOAL, null, null, 10, Instant.now());

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void attachesCorrelationIdFromMdcAsKafkaHeader() {
        MDC.put(CorrelationIdContext.MDC_KEY, "req-xyz-789");
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(completedSendResult());
        MatchEventProducer producer = new MatchEventProducer(kafkaTemplate, "match-events");

        producer.send(message);

        ArgumentCaptor<ProducerRecord<String, MatchEventMessage>> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(captor.capture());
        ProducerRecord<String, MatchEventMessage> sent = captor.getValue();

        assertThat(sent.key()).isEqualTo("42");
        assertThat(sent.headers().lastHeader(CorrelationIdContext.KAFKA_HEADER).value())
                .isEqualTo("req-xyz-789".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void omitsHeaderWhenNoCorrelationIdIsInScope() {
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(completedSendResult());
        MatchEventProducer producer = new MatchEventProducer(kafkaTemplate, "match-events");

        producer.send(message);

        ArgumentCaptor<ProducerRecord<String, MatchEventMessage>> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(captor.capture());

        assertThat(captor.getValue().headers().lastHeader(CorrelationIdContext.KAFKA_HEADER)).isNull();
    }

    @SuppressWarnings("unchecked")
    private CompletableFuture<SendResult<String, MatchEventMessage>> completedSendResult() {
        ProducerRecord<String, MatchEventMessage> record = new ProducerRecord<>("match-events", message.matchId().toString(), message);
        RecordMetadata metadata = new RecordMetadata(
                new TopicPartition("match-events", 0), 0, 0, 0, 0, 0);
        return CompletableFuture.completedFuture(new SendResult<>(record, metadata));
    }
}
