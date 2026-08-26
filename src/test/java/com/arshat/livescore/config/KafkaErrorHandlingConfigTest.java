package com.arshat.livescore.config;

import org.junit.jupiter.api.Test;
import org.springframework.util.backoff.BackOffExecution;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaErrorHandlingConfigTest {

    @Test
    void backOffIntervalsGrowExponentiallyUpToTheConfiguredMax() {
        ExponentialBackOffWithMaxRetries backOff =
                KafkaErrorHandlingConfig.buildBackOff(4, 500L, 2.0, 5000L);

        BackOffExecution execution = backOff.start();
        assertThat(execution.nextBackOff()).isEqualTo(500L);
        assertThat(execution.nextBackOff()).isEqualTo(1000L);
        assertThat(execution.nextBackOff()).isEqualTo(2000L);
        assertThat(execution.nextBackOff()).isEqualTo(BackOffExecution.STOP);
    }

    @Test
    void backOffNeverExceedsTheConfiguredMaxInterval() {
        ExponentialBackOffWithMaxRetries backOff =
                KafkaErrorHandlingConfig.buildBackOff(6, 1000L, 3.0, 4000L);

        BackOffExecution execution = backOff.start();
        assertThat(execution.nextBackOff()).isEqualTo(1000L);
        assertThat(execution.nextBackOff()).isEqualTo(3000L);
        assertThat(execution.nextBackOff()).isEqualTo(4000L);
        assertThat(execution.nextBackOff()).isEqualTo(4000L);
        assertThat(execution.nextBackOff()).isEqualTo(4000L);
        assertThat(execution.nextBackOff()).isEqualTo(BackOffExecution.STOP);
    }
}
