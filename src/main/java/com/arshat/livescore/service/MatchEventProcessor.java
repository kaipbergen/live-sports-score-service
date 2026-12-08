package com.arshat.livescore.service;

import com.arshat.livescore.domain.Event;
import com.arshat.livescore.domain.Match;
import com.arshat.livescore.domain.MatchStatus;
import com.arshat.livescore.domain.Score;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.exception.NotFoundException;
import com.arshat.livescore.repository.EventRepository;
import com.arshat.livescore.repository.MatchRepository;
import com.arshat.livescore.repository.ScoreRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Consumer-side business logic: persists the event and applies its effect on
 * match state (score, status) in a single transaction.
 */
@Service
public class MatchEventProcessor {

    private static final Logger log = LoggerFactory.getLogger(MatchEventProcessor.class);

    private final MatchRepository matchRepository;
    private final ScoreRepository scoreRepository;
    private final EventRepository eventRepository;
    private final MeterRegistry meterRegistry;
    private final CacheManager cacheManager;

    public MatchEventProcessor(MatchRepository matchRepository,
                               ScoreRepository scoreRepository,
                               EventRepository eventRepository,
                               MeterRegistry meterRegistry,
                               CacheManager cacheManager) {
        this.matchRepository = matchRepository;
        this.scoreRepository = scoreRepository;
        this.eventRepository = eventRepository;
        this.meterRegistry = meterRegistry;
        this.cacheManager = cacheManager;
    }

    @Transactional
    public void process(MatchEventMessage message) {
        Timer.Sample sample = Timer.start(meterRegistry);
        // Reported in the finally block below regardless of how process()
        // exits, so a thrown exception still shows up as a "failed" sample
        // instead of silently skewing throughput/latency metrics.
        String outcome = "failed";
        try {
            // Kafka is at-least-once: on redelivery the same eventId is skipped.
            if (eventRepository.existsByExternalId(message.eventId())) {
                log.info("Event {} already processed, skipping", message.eventId());
                outcome = "skipped";
                return;
            }

            Match match = matchRepository.findById(message.matchId())
                    .orElseThrow(() -> new NotFoundException("Match not found: " + message.matchId()));

            eventRepository.save(new Event(
                    message.eventId(), match, message.type(),
                    message.team(), message.player(), message.minute()));

            switch (message.type()) {
                case GOAL -> {
                    Score score = scoreRepository.findWithLockByMatchId(match.getId())
                            .orElseThrow(() -> new NotFoundException(
                                    "Score not found for match " + match.getId()));
                    score.addGoal(message.team());
                    scheduleScoreCacheEviction(message.matchId());
                }
                case MATCH_STARTED -> {
                    match.setStatus(MatchStatus.LIVE);
                    scheduleScoreCacheEviction(message.matchId());
                }
                case MATCH_FINISHED -> {
                    match.setStatus(MatchStatus.FINISHED);
                    scheduleScoreCacheEviction(message.matchId());
                }
                default -> {
                    // cards and substitutions don't affect ScoreResponse, no eviction needed
                }
            }
            outcome = "applied";
        } finally {
            recordMetrics(message, outcome, sample);
        }
    }

    /**
     * MatchService.getScore is @Cacheable, but that annotation only applies
     * through calls to the method's Spring proxy - this consumer-side write
     * path bypasses MatchService entirely, so the cache entry has to be
     * invalidated explicitly here instead.
     *
     * Deferred to afterCommit(): evicting inline, before this @Transactional
     * method's changes are actually committed, would leave a window where a
     * concurrent getScore() call re-populates the cache with the
     * about-to-be-stale pre-update value - which then nothing would ever
     * evict again before its TTL.
     */
    private void scheduleScoreCacheEviction(Long matchId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            evictScoreCache(matchId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                evictScoreCache(matchId);
            }
        });
    }

    private void evictScoreCache(Long matchId) {
        Cache cache = cacheManager.getCache(MatchService.SCORES_CACHE);
        if (cache != null) {
            cache.evict(matchId);
        }
    }

    private void recordMetrics(MatchEventMessage message, String outcome, Timer.Sample sample) {
        sample.stop(Timer.builder("match.events.processing")
                .description("Time to process a single match event end-to-end (DB write + state update)")
                .tag("event.type", message.type().name())
                .tag("outcome", outcome)
                .register(meterRegistry));
        meterRegistry.counter("match.events.processed",
                "event.type", message.type().name(), "outcome", outcome).increment();
    }
}
