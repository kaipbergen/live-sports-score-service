package com.arshat.livescore.kafka;

import com.arshat.livescore.domain.EventType;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.logging.CorrelationIdContext;
import com.arshat.livescore.service.MatchEventProcessor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.kafka.support.Acknowledgment;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MatchEventConsumerTest {

    @Mock
    private MatchEventProcessor processor;
    @Mock
    private Acknowledgment acknowledgment;

    private final MatchEventMessage message = new MatchEventMessage(
            UUID.randomUUID(), 1L, EventType.MATCH_STARTED, null, null, 0, Instant.now());

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private ConsumerRecord<String, MatchEventMessage> recordWithoutHeader() {
        return new ConsumerRecord<>("match-events", 0, 0L, message.matchId().toString(), message);
    }

    @Test
    void acknowledgesOnlyAfterProcessingSucceeds() {
        MatchEventConsumer consumer = new MatchEventConsumer(processor);

        consumer.onMatchEvent(recordWithoutHeader(), acknowledgment);

        InOrder inOrder = inOrder(processor, acknowledgment);
        inOrder.verify(processor).process(message);
        inOrder.verify(acknowledgment).acknowledge();
    }

    @Test
    void doesNotAcknowledgeWhenProcessingFails() {
        doThrow(new RuntimeException("DB write failed")).when(processor).process(any());
        MatchEventConsumer consumer = new MatchEventConsumer(processor);

        assertThatThrownBy(() -> consumer.onMatchEvent(recordWithoutHeader(), acknowledgment))
                .isInstanceOf(RuntimeException.class);

        verify(acknowledgment, never()).acknowledge();
    }

    @Test
    void restoresCorrelationIdFromKafkaHeaderWhilePresentThenClearsIt() {
        ConsumerRecord<String, MatchEventMessage> record = recordWithoutHeader();
        record.headers().add(new RecordHeader(
                CorrelationIdContext.KAFKA_HEADER, "req-abc-123".getBytes(StandardCharsets.UTF_8)));

        doAnswer(invocation -> {
            assertThat(MDC.get(CorrelationIdContext.MDC_KEY)).isEqualTo("req-abc-123");
            return null;
        }).when(processor).process(any());

        MatchEventConsumer consumer = new MatchEventConsumer(processor);
        consumer.onMatchEvent(record, acknowledgment);

        assertThat(MDC.get(CorrelationIdContext.MDC_KEY)).isNull();
    }

    @Test
    void leavesMdcUntouchedWhenRecordHasNoCorrelationIdHeader() {
        MatchEventConsumer consumer = new MatchEventConsumer(processor);

        consumer.onMatchEvent(recordWithoutHeader(), acknowledgment);

        assertThat(MDC.get(CorrelationIdContext.MDC_KEY)).isNull();
    }
}
