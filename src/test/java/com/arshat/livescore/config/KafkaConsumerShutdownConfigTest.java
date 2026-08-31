package com.arshat.livescore.config;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.kafka.config.ContainerCustomizer;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;
import org.springframework.kafka.listener.ContainerProperties;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaConsumerShutdownConfigTest {

    @Test
    void customizerAppliesTheConfiguredShutdownTimeoutToTheContainer() {
        KafkaConsumerShutdownConfig config = new KafkaConsumerShutdownConfig();
        ContainerCustomizer<Object, Object, ConcurrentMessageListenerContainer<Object, Object>> customizer =
                config.kafkaConsumerShutdownCustomizer(15000L);

        ConcurrentMessageListenerContainer<Object, Object> container = newContainer();

        customizer.configure(container);

        assertThat(container.getContainerProperties().getShutdownTimeout()).isEqualTo(15000L);
    }

    @Test
    void differentConfiguredValueIsAppliedVerbatim() {
        KafkaConsumerShutdownConfig config = new KafkaConsumerShutdownConfig();
        ContainerCustomizer<Object, Object, ConcurrentMessageListenerContainer<Object, Object>> customizer =
                config.kafkaConsumerShutdownCustomizer(2500L);

        ConcurrentMessageListenerContainer<Object, Object> container = newContainer();

        customizer.configure(container);

        assertThat(container.getContainerProperties().getShutdownTimeout()).isEqualTo(2500L);
    }

    @SuppressWarnings("unchecked")
    private ConcurrentMessageListenerContainer<Object, Object> newContainer() {
        ConsumerFactory<Object, Object> consumerFactory = Mockito.mock(ConsumerFactory.class);
        ContainerProperties containerProperties = new ContainerProperties("match-events");
        return new ConcurrentMessageListenerContainer<>(consumerFactory, containerProperties);
    }
}
