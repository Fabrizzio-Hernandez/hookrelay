package com.hookrelay.eventapi.integration;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Real PostgreSQL 16 and Apache Kafka 3.9 (KRaft) for integration tests. No H2, no embedded broker.
 */
@TestConfiguration(proxyBeanMethods = false)
public class HookRelayTestContainers {

    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> hookRelayPostgres() {
        return new PostgreSQLContainer<>("postgres:16-alpine");
    }

    @Bean
    @ServiceConnection
    KafkaContainer hookRelayKafka() {
        // Apache Kafka 3.9 rejects 0.0.0.0 in KRaft listeners; omitting the host binds all interfaces cleanly.
        return new KafkaContainer("apache/kafka:3.9.0")
                .withEnv("KAFKA_LISTENERS", "PLAINTEXT://:9092,BROKER://:9093,CONTROLLER://:9094")
                .withEnv("KAFKA_HEAP_OPTS", "-Xmx512m -Xms256m");
    }
}
