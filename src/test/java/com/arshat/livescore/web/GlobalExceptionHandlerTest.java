package com.arshat.livescore.web;

import com.arshat.livescore.exception.NotFoundException;
import com.arshat.livescore.logging.CorrelationIdContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

    @Test
    @SuppressWarnings("unchecked")
    void reportsConstraintViolationsAsBadRequestDetails() {
        ConstraintViolation<Object> violation = mock(ConstraintViolation.class);
        jakarta.validation.Path path = mock(jakarta.validation.Path.class);
        when(path.toString()).thenReturn("getMatches.size");
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn("must be less than or equal to 100");

        var body = handler.handleConstraintViolation(
                new ConstraintViolationException(Set.of(violation)));

        assertThat(body.get("error")).asString()
                .contains("getMatches.size")
                .contains("must be less than or equal to 100");
    }
}
