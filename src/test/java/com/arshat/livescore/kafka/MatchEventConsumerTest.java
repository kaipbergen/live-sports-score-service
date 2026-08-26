package com.arshat.livescore.kafka;

import com.arshat.livescore.domain.EventType;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.service.MatchEventProcessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

    @Test
    void acknowledgesOnlyAfterProcessingSucceeds() {
        MatchEventConsumer consumer = new MatchEventConsumer(processor);

        consumer.onMatchEvent(message, acknowledgment);

        InOrder inOrder = inOrder(processor, acknowledgment);
        inOrder.verify(processor).process(message);
        inOrder.verify(acknowledgment).acknowledge();
    }

    @Test
    void doesNotAcknowledgeWhenProcessingFails() {
        doThrow(new RuntimeException("DB write failed")).when(processor).process(any());
        MatchEventConsumer consumer = new MatchEventConsumer(processor);

        assertThatThrownBy(() -> consumer.onMatchEvent(message, acknowledgment))
                .isInstanceOf(RuntimeException.class);

        verify(acknowledgment, never()).acknowledge();
    }
}
