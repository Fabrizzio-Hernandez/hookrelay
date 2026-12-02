package com.hookrelay.eventapi.infrastructure.adapter.out.messaging;

import com.hookrelay.eventapi.application.port.out.EventPublisherPort;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class KafkaEventPublisherAdapter implements EventPublisherPort {

    private static final long SEND_TIMEOUT_SECONDS = 10;

    private final KafkaTemplate<String, String> kafkaTemplate;

    public KafkaEventPublisherAdapter(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void publish(String topic, String partitionKey, String payload) {
        try {
            kafkaTemplate.send(topic, partitionKey, payload)
                    .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing outbox event to Kafka", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to publish outbox event to Kafka topic " + topic, ex);
        }
    }
}
