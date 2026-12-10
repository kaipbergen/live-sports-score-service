package com.arshat.livescore.kafka;

import com.arshat.livescore.domain.EventType;
import com.arshat.livescore.domain.OutboxEvent;
import com.arshat.livescore.domain.OutboxStatus;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.SendResult;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayPublisherTest {

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Mock
    private OutboxEventRepository outboxEventRepository;
    @Mock
    private MatchEventProducer producer;

    @Test
    void relayPublishesNothingWhenThereAreNoPendingRows() {
        when(outboxEventRepository.findByStatusOrderByCreatedAtAsc(eq(OutboxStatus.PENDING), any()))
                .thenReturn(List.of());
        OutboxRelayPublisher relay = new OutboxRelayPublisher(outboxEventRepository, producer, objectMapper, 3, 1000);

        relay.relay();

        verify(producer, never()).send(any());
    }

    @Test
    void successfulPublishMarksTheRowSent() throws Exception {
        OutboxEvent event = pendingEvent();
        when(producer.send(any())).thenReturn(completedSendResult());
        OutboxRelayPublisher relay = new OutboxRelayPublisher(outboxEventRepository, producer, objectMapper, 3, 1000);

        relay.publish(event);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(event.getAttempts()).isZero();
        verify(outboxEventRepository).save(event);
    }

    @Test
    void failedPublishBelowMaxAttemptsStaysPendingForRetry() {
        OutboxEvent event = pendingEvent();
        when(producer.send(any())).thenReturn(CompletableFuture.failedFuture(new RuntimeException("Kafka unreachable")));
        OutboxRelayPublisher relay = new OutboxRelayPublisher(outboxEventRepository, producer, objectMapper, 3, 1000);

        relay.publish(event);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getLastError()).contains("Kafka unreachable");
        verify(outboxEventRepository).save(event);
    }

    @Test
    void failedPublishAtMaxAttemptsIsMarkedFailed() {
        OutboxEvent event = pendingEvent();
        when(producer.send(any())).thenReturn(CompletableFuture.failedFuture(new RuntimeException("Kafka unreachable")));
        OutboxRelayPublisher relay = new OutboxRelayPublisher(outboxEventRepository, producer, objectMapper, 1, 1000);

        relay.publish(event);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getAttempts()).isEqualTo(1);
        verify(outboxEventRepository).save(event);
    }

    private OutboxEvent pendingEvent() {
        MatchEventMessage message = new MatchEventMessage(
                UUID.randomUUID(), 7L, EventType.MATCH_STARTED, null, null, 0, Instant.now());
        try {
            return new OutboxEvent(message.eventId(), message.matchId(), objectMapper.writeValueAsString(message));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private CompletableFuture<SendResult<String, MatchEventMessage>> completedSendResult() {
        ProducerRecord<String, MatchEventMessage> record = new ProducerRecord<>("match-events", "7", null);
        RecordMetadata metadata = new RecordMetadata(new TopicPartition("match-events", 0), 0, 0, 0, 0, 0);
        return CompletableFuture.completedFuture(new SendResult<>(record, metadata));
    }
}
