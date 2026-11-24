package com.arshat.livescore.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-client-IP token bucket limiting how fast a single caller can publish
 * events via POST /matches/{id}/events. Deliberately scoped to that one
 * write-heavy endpoint rather than applied globally: GETs and the rarer
 * match-management endpoints aren't the abuse surface this guards against.
 *
 * In-memory only (no Redis) - fine for a single instance; horizontal scaling
 * would need a shared bucket store, same caveat as the rest of this service
 * today.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final String EVENTS_PATH_PATTERN = "/matches/*/events";

    private final boolean enabled;
    private final int capacity;
    private final double refillTokensPerSecond;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    public RateLimitFilter(
            @Value("${app.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.security.rate-limit.capacity:20}") int capacity,
            @Value("${app.security.rate-limit.refill-tokens-per-second:5}") double refillTokensPerSecond,
            ObjectMapper objectMapper) {
        this.enabled = enabled;
        this.capacity = capacity;
        this.refillTokensPerSecond = refillTokensPerSecond;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!enabled || !isRateLimited(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        TokenBucket bucket = buckets.computeIfAbsent(clientKey(request),
                key -> new TokenBucket(capacity, refillTokensPerSecond));

        if (bucket.tryConsume()) {
            filterChain.doFilter(request, response);
            return;
        }

        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(Math.max(1, (int) Math.ceil(1.0 / refillTokensPerSecond))));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), Map.of(
                "error", "Rate limit exceeded, try again later",
                "timestamp", Instant.now().toString()));
    }

    private boolean isRateLimited(HttpServletRequest request) {
        return "POST".equalsIgnoreCase(request.getMethod())
                && PATH_MATCHER.match(EVENTS_PATH_PATTERN, request.getRequestURI());
    }

    private String clientKey(HttpServletRequest request) {
        return request.getRemoteAddr();
    }

    /**
     * Not thread-safe by itself; callers synchronize on the instance so
     * concurrent requests from the same IP don't race the refill math.
     */
    private static final class TokenBucket {
        private final int capacity;
        private final double refillTokensPerSecond;
        private double tokens;
        private long lastRefillNanos;

        TokenBucket(int capacity, double refillTokensPerSecond) {
            this.capacity = capacity;
            this.refillTokensPerSecond = refillTokensPerSecond;
            this.tokens = capacity;
            this.lastRefillNanos = System.nanoTime();
        }

        synchronized boolean tryConsume() {
            refill();
            if (tokens >= 1.0) {
                tokens -= 1.0;
                return true;
            }
            return false;
        }

        private void refill() {
            long now = System.nanoTime();
            double elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0;
            lastRefillNanos = now;
            tokens = Math.min(capacity, tokens + elapsedSeconds * refillTokensPerSecond);
        }
    }
}
