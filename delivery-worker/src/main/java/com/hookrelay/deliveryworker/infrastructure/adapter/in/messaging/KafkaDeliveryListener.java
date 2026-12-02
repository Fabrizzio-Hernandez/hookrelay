package com.hookrelay.deliveryworker.infrastructure.adapter.in.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hookrelay.deliveryworker.application.port.in.DeliverWebhookUseCase;
import com.hookrelay.deliveryworker.application.port.in.HandleDeadLetterUseCase;
import com.hookrelay.deliveryworker.domain.exception.RetryableDeliveryException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.DltStrategy;
import org.springframework.kafka.retrytopic.SameIntervalTopicReuseStrategy;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

@Component
public class KafkaDeliveryListener {

    private static final Logger log = LoggerFactory.getLogger(KafkaDeliveryListener.class);

    private final DeliverWebhookUseCase deliverWebhookUseCase;
    private final HandleDeadLetterUseCase handleDeadLetterUseCase;
    private final ObjectMapper objectMapper;

    public KafkaDeliveryListener(
            DeliverWebhookUseCase deliverWebhookUseCase,
            HandleDeadLetterUseCase handleDeadLetterUseCase,
            ObjectMapper objectMapper
    ) {
        this.deliverWebhookUseCase = deliverWebhookUseCase;
        this.handleDeadLetterUseCase = handleDeadLetterUseCase;
        this.objectMapper = objectMapper;
    }

    @RetryableTopic(
            attempts = "${hookrelay.retry.max-attempts:5}",
            backoff = @Backoff(
                    delayExpression = "${hookrelay.retry.initial-delay-ms:2000}",
                    multiplierExpression = "${hookrelay.retry.multiplier:2.0}",
                    maxDelayExpression = "${hookrelay.retry.max-delay-ms:16000}"
            ),
            topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            sameIntervalTopicReuseStrategy = SameIntervalTopicReuseStrategy.SINGLE_TOPIC,
            include = {RetryableDeliveryException.class, ObjectOptimisticLockingFailureException.class},
            traversingCauses = "true",
            numPartitions = "3",
            replicationFactor = "1",
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(
            topics = "${hookrelay.kafka.deliveries-topic:webhooks.deliveries}",
            groupId = "${spring.kafka.consumer.group-id:delivery-worker-group}"
    )
    public void onDeliveryRequested(
            String rawMessage,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic
    ) {
        DeliveryRequestedMessage message = parseMessage(rawMessage);
        if (message == null || message.deliveryId() == null) {
            log.warn("Ignoring malformed delivery message from topic {}: {}", topic, rawMessage);
            return;
        }
        log.debug("Processing delivery {} from topic {} (replay={})", message.deliveryId(), topic, message.replay());
        deliverWebhookUseCase.deliver(message.deliveryId());
    }

    @DltHandler
    public void onDeadLetter(
            String rawMessage,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(name = KafkaHeaders.EXCEPTION_MESSAGE, required = false) String exceptionMessage
    ) {
        DeliveryRequestedMessage message = parseMessage(rawMessage);
        if (message == null || message.deliveryId() == null) {
            log.error("Ignoring malformed DLT message on topic {}: {}", topic, rawMessage);
            return;
        }
        String reason = (exceptionMessage != null && !exceptionMessage.isBlank())
                ? exceptionMessage
                : "Exhausted all retry attempts";
        log.warn("Moving delivery {} to DEAD_LETTERED from DLT topic {}: {}", message.deliveryId(), topic, reason);
        handleDeadLetterUseCase.markDeadLettered(message.deliveryId(), reason);
    }

    private DeliveryRequestedMessage parseMessage(String rawMessage) {
        try {
            return objectMapper.readValue(rawMessage, DeliveryRequestedMessage.class);
        } catch (JsonProcessingException ex) {
            log.error("Failed to deserialize DeliveryRequestedMessage: {}", ex.getMessage());
            return null;
        }
    }
}
