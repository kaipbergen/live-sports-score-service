package com.arshat.livescore.service;

import com.arshat.livescore.config.CacheConfig;
import com.arshat.livescore.domain.Match;
import com.arshat.livescore.domain.Score;
import com.arshat.livescore.dto.ScoreResponse;
import com.arshat.livescore.repository.EventRepository;
import com.arshat.livescore.repository.MatchRepository;
import com.arshat.livescore.repository.OutboxEventRepository;
import com.arshat.livescore.repository.ScoreRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies MatchService.getScore is actually served from Redis on a cache
 * hit - not just that the @Cacheable annotation is present, but that the
 * JSON-serialized ScoreResponse round-trips through a real Redis instance
 * (CacheConfig.jsonValueSerializationCustomizer) and that a repeated call
 * skips the repositories entirely.
 *
 * Uses a plain AnnotationConfigApplicationContext with mocked repositories
 * instead of @SpringBootTest, so this doesn't need Kafka/Postgres - only the
 * caching slice (MatchService + CacheConfig + a Redis-backed CacheManager).
 */
@Testcontainers
class ScoreCacheIntegrationTest {

    @Container
    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    private MatchRepository matchRepository;
    private ScoreRepository scoreRepository;
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        matchRepository = mock(MatchRepository.class);
        scoreRepository = mock(ScoreRepository.class);
        EventRepository eventRepository = mock(EventRepository.class);
        OutboxEventRepository outboxEventRepository = mock(OutboxEventRepository.class);

        context = new AnnotationConfigApplicationContext();
        context.registerBean(MatchRepository.class, () -> matchRepository);
        context.registerBean(ScoreRepository.class, () -> scoreRepository);
        context.registerBean(EventRepository.class, () -> eventRepository);
        context.registerBean(OutboxEventRepository.class, () -> outboxEventRepository);
        context.register(TestRedisConfig.class, CacheConfig.class, MatchService.class);
        context.refresh();

        // Both test methods use matchId 1L against the same real Redis
        // instance (started once per class) - clear it so one test's cache
        // entry can't make the next test's "cache miss" assertion a false
        // negative.
        Cache scoresCache = context.getBean(CacheManager.class).getCache(MatchService.SCORES_CACHE);
        assertThat(scoresCache).isNotNull();
        scoresCache.clear();
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @Test
    void secondCallForTheSameMatchIsServedFromTheRedisCacheNotTheRepositories() {
        MatchService matchService = context.getBean(MatchService.class);
        Match match = new Match("Zenit", "CSKA", Instant.now());
        ReflectionTestUtils.setField(match, "id", 1L);
        Score score = new Score(match);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match));
        when(scoreRepository.findByMatchId(1L)).thenReturn(Optional.of(score));

        ScoreResponse first = matchService.getScore(1L);
        ScoreResponse second = matchService.getScore(1L);

        assertThat(second).isEqualTo(first);
        verify(matchRepository, times(1)).findById(1L);
        verify(scoreRepository, times(1)).findByMatchId(1L);
    }

    @Test
    void differentMatchIdsAreCachedSeparately() {
        MatchService matchService = context.getBean(MatchService.class);
        Match match1 = new Match("Zenit", "CSKA", Instant.now());
        ReflectionTestUtils.setField(match1, "id", 1L);
        Match match2 = new Match("Spartak", "Dynamo", Instant.now());
        ReflectionTestUtils.setField(match2, "id", 2L);
        when(matchRepository.findById(1L)).thenReturn(Optional.of(match1));
        when(matchRepository.findById(2L)).thenReturn(Optional.of(match2));
        when(scoreRepository.findByMatchId(1L)).thenReturn(Optional.of(new Score(match1)));
        when(scoreRepository.findByMatchId(2L)).thenReturn(Optional.of(new Score(match2)));

        ScoreResponse scoreForMatch1 = matchService.getScore(1L);
        ScoreResponse scoreForMatch2 = matchService.getScore(2L);

        assertThat(scoreForMatch1.homeTeam()).isEqualTo("Zenit");
        assertThat(scoreForMatch2.homeTeam()).isEqualTo("Spartak");
        verify(matchRepository, times(1)).findById(1L);
        verify(matchRepository, times(1)).findById(2L);
    }

    @Configuration
    static class TestRedisConfig {

        @Bean
        RedisConnectionFactory redisConnectionFactory() {
            return new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        }

        @Bean
        ObjectMapper objectMapper() {
            // Not findAndRegisterModules(): on this classpath that also
            // picks up jackson-module-scala (a transitive test dependency
            // of spring-kafka-test/kafka_2.13), whose DefaultScalaModule
            // hijacks Map deserialization project-wide. Boot's own
            // auto-configured ObjectMapper bean doesn't use ServiceLoader
            // discovery either, so this mirrors production.
            return new ObjectMapper().registerModule(new JavaTimeModule());
        }

        /**
         * Exercises the same customizer MatchEventProcessor/CacheConfig uses in
         * production, instead of a plain default RedisCacheManager, so this test
         * also catches a serializer regression.
         */
        @Bean
        CacheManager cacheManager(RedisConnectionFactory connectionFactory, ObjectMapper objectMapper) {
            CacheConfig cacheConfig = new CacheConfig();
            RedisCacheManager.RedisCacheManagerBuilder builder = RedisCacheManager.builder(connectionFactory);
            cacheConfig.scoresCacheCustomizer(objectMapper).customize(builder);
            return builder.build();
        }
    }
}
