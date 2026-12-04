package com.arshat.livescore.logging;

/**
 * Shared constants for correlation id propagation: the HTTP request carries
 * it in a header, it lives in the MDC for the lifetime of the request (and
 * the async Kafka send callback), and it rides along as a Kafka record
 * header so the consumer can restore it before processing the message.
 */
public final class CorrelationIdContext {

    public static final String HTTP_HEADER = "X-Correlation-Id";
    public static final String KAFKA_HEADER = "correlationId";
    public static final String MDC_KEY = "correlationId";

    private CorrelationIdContext() {
    }
}
