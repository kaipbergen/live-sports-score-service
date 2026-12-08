package com.arshat.livescore.config;

import com.arshat.livescore.dto.ScoreResponse;
import com.arshat.livescore.service.MatchService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

/**
 * Backs the @Cacheable score reads (MatchService.getScore) with Redis. The
 * "scores" cache only ever holds ScoreResponse, so it's serialized with a
 * type-scoped Jackson serializer (readValue(bytes, ScoreResponse.class))
 * rather than GenericJackson2JsonRedisSerializer's polymorphic "@class"
 * handling - that generic form needs Jackson default typing active to
 * reconstruct the right type on read, which Java records don't get under
 * the safe NON_FINAL default-typing setting (records are final), and
 * widening to EVERYTHING just to cover records isn't worth it for a cache
 * with exactly one known value type.
 */
@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    public RedisCacheManagerBuilderCustomizer scoresCacheCustomizer(ObjectMapper objectMapper) {
        RedisSerializationContext.SerializationPair<ScoreResponse> valueSerializer =
                RedisSerializationContext.SerializationPair.fromSerializer(
                        new Jackson2JsonRedisSerializer<>(objectMapper, ScoreResponse.class));
        return builder -> builder.withCacheConfiguration(MatchService.SCORES_CACHE,
                RedisCacheConfiguration.defaultCacheConfig().serializeValuesWith(valueSerializer));
    }
}
