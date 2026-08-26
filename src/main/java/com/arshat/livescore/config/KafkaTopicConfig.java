package com.arshat.livescore.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopic matchEventsTopic(@Value("${app.kafka.match-events-topic}") String topic) {
        return TopicBuilder.name(topic)
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic matchEventsDeadLetterTopic(@Value("${app.kafka.match-events-topic}") String topic) {
        // Spring Kafka's DeadLetterPublishingRecoverer defaults to "<topic>-dlt".
        return TopicBuilder.name(topic + "-dlt")
                .partitions(3)
                .replicas(1)
                .build();
    }
}
