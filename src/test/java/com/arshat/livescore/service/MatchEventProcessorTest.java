package com.arshat.livescore.service;

import com.arshat.livescore.domain.Event;
import com.arshat.livescore.domain.EventType;
import com.arshat.livescore.domain.Match;
import com.arshat.livescore.domain.MatchStatus;
import com.arshat.livescore.domain.Score;
import com.arshat.livescore.domain.TeamSide;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.exception.NotFoundException;
import com.arshat.livescore.repository.EventRepository;
import com.arshat.livescore.repository.MatchRepository;
import com.arshat.livescore.repository.ScoreRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MatchEventProcessorTest {

    @Mock
    private MatchRepository matchRepository;
    @Mock
    private ScoreRepository scoreRepository;
    @Mock
    private EventRepository eventRepository;

    private SimpleMeterRegistry meterRegistry;
    private ConcurrentMapCacheManager cacheManager;
    private MatchEventProcessor processor;

    private Match match;
    private Score score;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        cacheManager = new ConcurrentMapCacheManager(MatchService.SCORES_CACHE);
        processor = new MatchEventProcessor(
                matchRepository, scoreRepository, eventRepository, meterRegistry, cacheManager);
        match = new Match("Zenit", "Spartak", Instant.now());
        score = new Score(match);
    }

    private void seedScoreCacheEntry(Long matchId) {
        requireScoresCache().put(matchId, "stale-cached-response");
    }

    private Cache requireScoresCache() {
        Cache cache = cacheManager.getCache(MatchService.SCORES_CACHE);
        assertThat(cache).isNotNull();
        return cache;
    }

    @Test
    void goalIncrementsHomeScore() {
        MatchEventMessage message = goal(TeamSide.HOME);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));
        when(scoreRepository.findWithLockByMatchId(any())).thenReturn(Optional.of(score));

        processor.process(message);

        assertThat(score.getHomeGoals()).isEqualTo(1);
        assertThat(score.getAwayGoals()).isZero();
        verify(eventRepository).save(any(Event.class));
    }

    @Test
    void goalIncrementsAwayScore() {
        MatchEventMessage message = goal(TeamSide.AWAY);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));
        when(scoreRepository.findWithLockByMatchId(any())).thenReturn(Optional.of(score));

        processor.process(message);

        assertThat(score.getAwayGoals()).isEqualTo(1);
    }

    @Test
    void duplicateEventIsSkipped() {
        MatchEventMessage message = goal(TeamSide.HOME);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(true);

        processor.process(message);

        verify(eventRepository, never()).save(any());
        assertThat(score.getHomeGoals()).isZero();
    }

    @Test
    void matchStartedSwitchesStatusToLive() {
        MatchEventMessage message = new MatchEventMessage(
                UUID.randomUUID(), 1L, EventType.MATCH_STARTED, null, null, 1, Instant.now());
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));

        processor.process(message);

        assertThat(match.getStatus()).isEqualTo(MatchStatus.LIVE);
    }

    @Test
    void goalEvictsTheCachedScoreForTheMatch() {
        seedScoreCacheEntry(1L);
        MatchEventMessage message = goal(TeamSide.HOME);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));
        when(scoreRepository.findWithLockByMatchId(any())).thenReturn(Optional.of(score));

        processor.process(message);

        assertThat(requireScoresCache().get(1L)).isNull();
    }

    @Test
    void matchStartedEvictsTheCachedScoreForTheMatch() {
        seedScoreCacheEntry(1L);
        MatchEventMessage message = new MatchEventMessage(
                UUID.randomUUID(), 1L, EventType.MATCH_STARTED, null, null, 1, Instant.now());
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));

        processor.process(message);

        assertThat(requireScoresCache().get(1L)).isNull();
    }

    @Test
    void matchFinishedEvictsTheCachedScoreForTheMatch() {
        seedScoreCacheEntry(1L);
        MatchEventMessage message = new MatchEventMessage(
                UUID.randomUUID(), 1L, EventType.MATCH_FINISHED, null, null, 90, Instant.now());
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));

        processor.process(message);

        assertThat(match.getStatus()).isEqualTo(MatchStatus.FINISHED);
        assertThat(requireScoresCache().get(1L)).isNull();
    }

    @Test
    void withinAnActiveTransactionCacheEvictionIsDeferredUntilAfterCommit() {
        seedScoreCacheEntry(1L);
        MatchEventMessage message = goal(TeamSide.HOME);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));
        when(scoreRepository.findWithLockByMatchId(any())).thenReturn(Optional.of(score));

        TransactionSynchronizationManager.initSynchronization();
        try {
            processor.process(message);

            // Not evicted yet - the transaction hasn't committed, so a reader
            // racing in here must not be left with a stale cache entry that
            // never gets invalidated.
            assertThat(requireScoresCache().get(1L)).isNotNull();

            for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCommit();
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        assertThat(requireScoresCache().get(1L)).isNull();
    }

    @Test
    void cardEventsDoNotTouchTheScoreCache() {
        seedScoreCacheEntry(1L);
        MatchEventMessage message = new MatchEventMessage(
                UUID.randomUUID(), 1L, EventType.YELLOW_CARD, TeamSide.HOME, "Player", 30, Instant.now());
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));

        processor.process(message);

        assertThat(requireScoresCache().get(1L)).isNotNull();
    }

    @Test
    void unknownMatchThrowsNotFound() {
        MatchEventMessage message = goal(TeamSide.HOME);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> processor.process(message))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void recordsAppliedOutcomeMetricsForASuccessfullyProcessedEvent() {
        MatchEventMessage message = goal(TeamSide.HOME);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));
        when(scoreRepository.findWithLockByMatchId(any())).thenReturn(Optional.of(score));

        processor.process(message);

        assertThat(meterRegistry.counter("match.events.processed", "event.type", "GOAL", "outcome", "applied")
                .count()).isEqualTo(1.0);
        assertThat(meterRegistry.get("match.events.processing")
                .tag("event.type", "GOAL").tag("outcome", "applied")
                .timer().count()).isEqualTo(1);
    }

    @Test
    void recordsSkippedOutcomeMetricsForADuplicateEvent() {
        MatchEventMessage message = goal(TeamSide.HOME);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(true);

        processor.process(message);

        assertThat(meterRegistry.counter("match.events.processed", "event.type", "GOAL", "outcome", "skipped")
                .count()).isEqualTo(1.0);
    }

    @Test
    void recordsFailedOutcomeMetricsWhenProcessingThrows() {
        MatchEventMessage message = goal(TeamSide.HOME);
        when(eventRepository.existsByExternalId(message.eventId())).thenReturn(false);
        when(matchRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> processor.process(message)).isInstanceOf(NotFoundException.class);

        assertThat(meterRegistry.counter("match.events.processed", "event.type", "GOAL", "outcome", "failed")
                .count()).isEqualTo(1.0);
    }

    private MatchEventMessage goal(TeamSide side) {
        return new MatchEventMessage(
                UUID.randomUUID(), 1L, EventType.GOAL, side, "Player", 10, Instant.now());
    }
}
