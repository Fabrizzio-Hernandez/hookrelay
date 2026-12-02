package com.hookrelay.deliveryworker.integration;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.MountableFile;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Real PostgreSQL 16 (initialized directly from event-api's Flyway V1 SQL) and Apache Kafka 3.9 KRaft.
 */
@TestConfiguration(proxyBeanMethods = false)
public class WorkerTestContainers {

    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> workerPostgres() {
        Path migration = resolveV1Migration();
        return new PostgreSQLContainer<>("postgres:16-alpine")
                .withCopyFileToContainer(
                        MountableFile.forHostPath(migration),
                        "/docker-entrypoint-initdb.d/01-v1-init.sql"
                );
    }

    @Bean
    @ServiceConnection
    KafkaContainer workerKafka() {
        return new KafkaContainer("apache/kafka:3.9.0")
                .withEnv("KAFKA_LISTENERS", "PLAINTEXT://:9092,BROKER://:9093,CONTROLLER://:9094")
                .withEnv("KAFKA_HEAP_OPTS", "-Xmx512m -Xms256m");
    }

    private static Path resolveV1Migration() {
        Path fromModule = Path.of("../event-api/src/main/resources/db/migration/V1__init_schema.sql")
                .toAbsolutePath().normalize();
        if (Files.exists(fromModule)) {
            return fromModule;
        }
        Path fromRoot = Path.of("event-api/src/main/resources/db/migration/V1__init_schema.sql")
                .toAbsolutePath().normalize();
        if (Files.exists(fromRoot)) {
            return fromRoot;
        }
        throw new IllegalStateException("Could not locate Flyway V1__init_schema.sql for worker IT");
    }
}
