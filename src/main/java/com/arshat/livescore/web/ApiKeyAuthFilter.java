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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

/**
 * Optional shared-secret gate on the mutating endpoints under /matches. Off
 * by default (app.security.api-key.enabled=false) so the service keeps
 * working unauthenticated out of the box; set an API key via env var to
 * require it, e.g. once a deployment is reachable from outside a trusted
 * network. GETs are never gated - this protects writes, not read access.
 */
@Component
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final String MATCHES_PATH_PATTERN = "/matches/**";
    private static final Set<String> WRITE_METHODS = Set.of("POST", "PATCH", "PUT", "DELETE");

    private final boolean enabled;
    private final String headerName;
    private final byte[] apiKeyBytes;
    private final ObjectMapper objectMapper;

    public ApiKeyAuthFilter(
            @Value("${app.security.api-key.enabled:false}") boolean enabled,
            @Value("${app.security.api-key.header-name:X-API-Key}") String headerName,
            @Value("${app.security.api-key.value:}") String apiKey,
            ObjectMapper objectMapper) {
        if (enabled && apiKey.isBlank()) {
            throw new IllegalStateException(
                    "app.security.api-key.enabled is true but app.security.api-key.value is empty; "
                            + "set it (e.g. via the API_KEY env var) or disable the gate");
        }
        this.enabled = enabled;
        this.headerName = headerName;
        this.apiKeyBytes = apiKey.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!enabled || !isProtectedWrite(request) || matchesConfiguredKey(request.getHeader(headerName))) {
            filterChain.doFilter(request, response);
            return;
        }

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), Map.of(
                "error", "Missing or invalid " + headerName + " header",
                "timestamp", Instant.now().toString()));
    }

    private boolean isProtectedWrite(HttpServletRequest request) {
        return WRITE_METHODS.contains(request.getMethod().toUpperCase())
                && PATH_MATCHER.match(MATCHES_PATH_PATTERN, request.getRequestURI());
    }

    private boolean matchesConfiguredKey(String provided) {
        if (provided == null) {
            return false;
        }
        // Constant-time comparison so response timing doesn't leak how many
        // leading bytes of a guessed key were correct.
        return MessageDigest.isEqual(apiKeyBytes, provided.getBytes(StandardCharsets.UTF_8));
    }
}
