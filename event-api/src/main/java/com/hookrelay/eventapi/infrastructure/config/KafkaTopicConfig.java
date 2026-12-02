package com.hookrelay.eventapi.infrastructure.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Bean
    NewTopic deliveriesTopic(HookRelayProperties properties) {
        return TopicBuilder.name(properties.kafka().deliveriesTopic())
                .partitions(3)
                .replicas(1)
                .build();
    }
}
