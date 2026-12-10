package com.arshat.livescore.service;

import com.arshat.livescore.domain.Event;
import com.arshat.livescore.domain.EventType;
import com.arshat.livescore.domain.Match;
import com.arshat.livescore.domain.MatchStatus;
import com.arshat.livescore.domain.OutboxEvent;
import com.arshat.livescore.domain.Score;
import com.arshat.livescore.dto.CreateEventRequest;
import com.arshat.livescore.dto.CreateMatchRequest;
import com.arshat.livescore.dto.EventResponse;
import com.arshat.livescore.dto.MatchEventMessage;
import com.arshat.livescore.dto.MatchResponse;
import com.arshat.livescore.dto.PageResponse;
import com.arshat.livescore.dto.ScoreResponse;
import com.arshat.livescore.dto.UpdateMatchStatusRequest;
import com.arshat.livescore.exception.NotFoundException;
import com.arshat.livescore.repository.EventRepository;
import com.arshat.livescore.repository.MatchRepository;
import com.arshat.livescore.repository.OutboxEventRepository;
import com.arshat.livescore.repository.ScoreRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class MatchService {

    /** Cache name for ScoreResponse reads, keyed by matchId - see CacheConfig
     *  and the explicit eviction in MatchEventProcessor. */
    public static final String SCORES_CACHE = "scores";

    private final MatchRepository matchRepository;
    private final ScoreRepository scoreRepository;
    private final EventRepository eventRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public MatchService(MatchRepository matchRepository,
                        ScoreRepository scoreRepository,
                        EventRepository eventRepository,
                        OutboxEventRepository outboxEventRepository,
                        ObjectMapper objectMapper) {
        this.matchRepository = matchRepository;
        this.scoreRepository = scoreRepository;
        this.eventRepository = eventRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public MatchResponse createMatch(CreateMatchRequest request) {
        Match match = matchRepository.save(
                new Match(request.homeTeam(), request.awayTeam(), request.startTime()));
        scoreRepository.save(new Score(match));
        return MatchResponse.from(match);
    }

    /**
     * A replayed request with a previously-seen Idempotency-Key returns the
     * match created by the first request instead of creating a duplicate.
     */
    @Transactional
    public MatchCreationResult createMatch(CreateMatchRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return new MatchCreationResult(createMatch(request), true);
        }
        return matchRepository.findByIdempotencyKey(idempotencyKey)
                .map(existing -> new MatchCreationResult(MatchResponse.from(existing), false))
                .orElseGet(() -> {
                    Match match = new Match(request.homeTeam(), request.awayTeam(), request.startTime());
                    match.setIdempotencyKey(idempotencyKey);
                    match = matchRepository.save(match);
                    scoreRepository.save(new Score(match));
                    return new MatchCreationResult(MatchResponse.from(match), true);
                });
    }

    public record MatchCreationResult(MatchResponse response, boolean created) {
    }

    @Transactional
    public List<MatchResponse> createMatches(List<CreateMatchRequest> requests) {
        return requests.stream()
                .map(this::createMatch)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<MatchResponse> getMatches(Pageable pageable, MatchStatus status) {
        Page<Match> matches = status != null
                ? matchRepository.findByStatus(status, pageable)
                : matchRepository.findAll(pageable);
        return PageResponse.from(matches.map(MatchResponse::from));
    }

    @Transactional(readOnly = true)
    public MatchResponse getMatch(Long matchId) {
        return MatchResponse.from(requireMatch(matchId));
    }

    @Transactional
    public MatchResponse updateStatus(Long matchId, UpdateMatchStatusRequest request) {
        Match match = requireMatch(matchId);
        match.setStatus(request.status());
        return MatchResponse.from(match);
    }

    @Transactional
    public void deleteMatch(Long matchId) {
        Match match = requireMatch(matchId);
        eventRepository.deleteByMatchId(matchId);
        scoreRepository.deleteByMatchId(matchId);
        matchRepository.delete(match);
    }

    @Cacheable(cacheNames = SCORES_CACHE, key = "#matchId")
    @Transactional(readOnly = true)
    public ScoreResponse getScore(Long matchId) {
        Match match = requireMatch(matchId);
        Score score = scoreRepository.findByMatchId(matchId)
                .orElseThrow(() -> new NotFoundException("Score not found for match " + matchId));
        return ScoreResponse.from(match, score);
    }

    @Transactional(readOnly = true)
    public PageResponse<EventResponse> getEvents(Long matchId, EventType type, Pageable pageable) {
        requireMatch(matchId);
        Page<Event> events = type != null
                ? eventRepository.findByMatchIdAndTypeOrderByCreatedAtAsc(matchId, type, pageable)
                : eventRepository.findByMatchIdOrderByCreatedAtAsc(matchId, pageable);
        return PageResponse.from(events.map(EventResponse::from));
    }

    /**
     * Validates the request against current match state and writes the event
     * to the outbox table in the same local transaction - the actual Kafka
     * publish happens afterward, out-of-band, via OutboxRelayPublisher. This
     * is what makes the publish step durable: a crash or a Kafka outage right
     * after this method returns can't lose the event, only delay it, since
     * the row is already committed and will be retried from the outbox.
     * The DB state (score, match status) is updated asynchronously by the
     * consumer once the relay gets the event onto the topic.
     */
    @Transactional
    public UUID publishEvent(Long matchId, CreateEventRequest request) {
        Match match = requireMatch(matchId);
        if (match.getStatus() == MatchStatus.FINISHED) {
            throw new IllegalStateException("Match " + matchId + " is already finished");
        }
        if (request.type() == EventType.GOAL && request.team() == null) {
            throw new IllegalArgumentException("team (HOME/AWAY) is required for GOAL events");
        }
        MatchEventMessage message = new MatchEventMessage(
                UUID.randomUUID(),
                matchId,
                request.type(),
                request.team(),
                request.player(),
                request.minute(),
                Instant.now()
        );
        outboxEventRepository.save(new OutboxEvent(message.eventId(), matchId, serialize(message)));
        return message.eventId();
    }

    private String serialize(MatchEventMessage message) {
        try {
            return objectMapper.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            // MatchEventMessage is a plain record of primitives/enums/UUID/Instant -
            // not expected to ever fail to serialize; wrapped as unchecked so
            // publishEvent's signature doesn't leak a Jackson-specific checked
            // exception to its callers.
            throw new IllegalStateException("Failed to serialize match event " + message.eventId(), e);
        }
    }

    private Match requireMatch(Long matchId) {
        return matchRepository.findById(matchId)
                .orElseThrow(() -> new NotFoundException("Match not found: " + matchId));
    }
}
