package com.arshat.livescore.web;

import com.arshat.livescore.exception.NotFoundException;
import com.arshat.livescore.logging.CorrelationIdContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void includesCorrelationIdWhenOneIsInScope() {
        MDC.put(CorrelationIdContext.MDC_KEY, "req-error-123");

        var body = handler.handleNotFound(new NotFoundException("Match not found: 1"));

        assertThat(body).containsEntry("correlationId", "req-error-123");
        assertThat(body).containsEntry("error", "Match not found: 1");
        assertThat(body).containsKey("timestamp");
    }

    @Test
    void omitsCorrelationIdWhenNoneIsInScope() {
        var body = handler.handleNotFound(new NotFoundException("Match not found: 1"));

        assertThat(body).doesNotContainKey("correlationId");
    }
}
