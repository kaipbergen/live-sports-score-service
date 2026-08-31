package com.arshat.livescore.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ContainerCustomizer;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;

/**
 * On shutdown, ConcurrentMessageListenerContainer#stop() blocks the consumer
 * thread's current poll iteration to completion (process + manual ack) before
 * returning, up to this timeout - so a record already being processed when
 * the app shuts down gets to finish its DB write and commit its offset
 * instead of being abandoned mid-write and redelivered on the next start.
 */
@Configuration
public class KafkaConsumerShutdownConfig {

    @Bean
    public ContainerCustomizer<Object, Object, ConcurrentMessageListenerContainer<Object, Object>>
            kafkaConsumerShutdownCustomizer(
                    @Value("${app.kafka.consumer-shutdown-timeout-ms}") long shutdownTimeoutMs) {
        return container -> container.getContainerProperties().setShutdownTimeout(shutdownTimeoutMs);
    }
}
