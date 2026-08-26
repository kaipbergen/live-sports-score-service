package com.arshat.livescore.config;

import com.arshat.livescore.dto.MatchEventMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

/**
 * Consumer records that keep failing processing (e.g. a transient DB issue) are
 * retried with exponential backoff, then published as-is to "<topic>-dlt" instead
 * of blocking the partition forever or being silently dropped.
 */
@Configuration
public class KafkaErrorHandlingConfig {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<String, MatchEventMessage> kafkaTemplate,
            @Value("${app.kafka.consumer-retry.max-attempts}") int maxAttempts,
            @Value("${app.kafka.consumer-retry.initial-backoff-ms}") long initialBackOffMs,
            @Value("${app.kafka.consumer-retry.backoff-multiplier}") double backOffMultiplier,
            @Value("${app.kafka.consumer-retry.max-backoff-ms}") long maxBackOffMs) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);
        ExponentialBackOffWithMaxRetries backOff =
                buildBackOff(maxAttempts, initialBackOffMs, backOffMultiplier, maxBackOffMs);
        return new DefaultErrorHandler(recoverer, backOff);
    }

    static ExponentialBackOffWithMaxRetries buildBackOff(
            int maxAttempts, long initialBackOffMs, double backOffMultiplier, long maxBackOffMs) {
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(maxAttempts - 1);
        backOff.setInitialInterval(initialBackOffMs);
        backOff.setMultiplier(backOffMultiplier);
        backOff.setMaxInterval(maxBackOffMs);
        return backOff;
    }
}
