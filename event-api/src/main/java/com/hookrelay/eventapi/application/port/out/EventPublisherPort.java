package com.hookrelay.eventapi.application.port.out;

public interface EventPublisherPort {

    void publish(String topic, String partitionKey, String payload);
}
