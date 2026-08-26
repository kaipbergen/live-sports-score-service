package com.arshat.livescore.config;

import com.arshat.livescore.dto.MatchEventMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Consumer records that keep failing processing (e.g. a transient DB issue) are
 * retried a fixed number of times, then published as-is to "<topic>-dlt" instead
 * of blocking the partition forever or being silently dropped.
 */
@Configuration
public class KafkaErrorHandlingConfig {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<String, MatchEventMessage> kafkaTemplate,
            @Value("${app.kafka.consumer-retry.max-attempts}") int maxAttempts,
            @Value("${app.kafka.consumer-retry.backoff-ms}") long backOffMs) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);
        return new DefaultErrorHandler(recoverer, new FixedBackOff(backOffMs, maxAttempts - 1));
    }
}
