package com.arshat.livescore.service;

import com.arshat.livescore.domain.EventType;
import com.arshat.livescore.domain.Match;
import com.arshat.livescore.domain.MatchStatus;
import com.arshat.livescore.domain.OutboxEvent;
import com.arshat.livescore.domain.OutboxStatus;
import com.arshat.livescore.domain.TeamSide;
import com.arshat.livescore.dto.CreateEventRequest;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.exception.NotFoundException;
import com.arshat.livescore.repository.EventRepository;
import com.arshat.livescore.repository.MatchRepository;
import com.arshat.livescore.repository.OutboxEventRepository;
import com.arshat.livescore.repository.ScoreRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * publishEvent's job is now to validate and write a durable outbox row
 * instead of calling the Kafka producer directly - these tests pin that
 * contract (see OutboxRelayPublisherTest for the other half, actually
 * getting the row onto Kafka).
 */
@ExtendWith(MockitoExtension.class)
class MatchServiceTest {

    @Mock
    private MatchRepository matchRepository;
    @Mock
    private ScoreRepository scoreRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private OutboxEventRepository outboxEventRepository;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private MatchService matchService;
    private Match match;

    @BeforeEach
    void setUp() {
        matchService = new MatchService(matchRepository, scoreRepository, eventRepository,
                outboxEventRepository, objectMapper);

        match = new Match("Zenit", "CSKA", Instant.now());
        ReflectionTestUtils.setField(match, "id", 7L);
    }

    @Test
    void writesAPendingOutboxRowForAValidEvent() throws Exception {
        when(matchRepository.findById(7L)).thenReturn(Optional.of(match));

        UUID eventId = matchService.publishEvent(7L,
                new CreateEventRequest(EventType.GOAL, TeamSide.HOME, "Ivanov", 12));

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(captor.capture());
        OutboxEvent saved = captor.getValue();

        assertThat(saved.getId()).isEqualTo(eventId);
        assertThat(saved.getMatchId()).isEqualTo(7L);
        assertThat(saved.getStatus()).isEqualTo(OutboxStatus.PENDING);

        MatchEventMessage message = objectMapper.readValue(saved.getPayload(), MatchEventMessage.class);
        assertThat(message.eventId()).isEqualTo(eventId);
        assertThat(message.matchId()).isEqualTo(7L);
        assertThat(message.type()).isEqualTo(EventType.GOAL);
        assertThat(message.team()).isEqualTo(TeamSide.HOME);
        assertThat(message.player()).isEqualTo("Ivanov");
        assertThat(message.minute()).isEqualTo(12);
    }

    @Test
    void rejectsEventsForAnAlreadyFinishedMatch() {
        match.setStatus(MatchStatus.FINISHED);
        when(matchRepository.findById(7L)).thenReturn(Optional.of(match));

        assertThatThrownBy(() -> matchService.publishEvent(7L,
                new CreateEventRequest(EventType.GOAL, TeamSide.HOME, "Ivanov", 12)))
                .isInstanceOf(IllegalStateException.class);

        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    void rejectsAGoalEventWithoutATeam() {
        when(matchRepository.findById(7L)).thenReturn(Optional.of(match));

        assertThatThrownBy(() -> matchService.publishEvent(7L,
                new CreateEventRequest(EventType.GOAL, null, "Ivanov", 12)))
                .isInstanceOf(IllegalArgumentException.class);

        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    void rejectsEventsForAnUnknownMatch() {
        when(matchRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> matchService.publishEvent(99L,
                new CreateEventRequest(EventType.MATCH_STARTED, null, null, 0)))
                .isInstanceOf(NotFoundException.class);

        verify(outboxEventRepository, never()).save(any());
    }
}
