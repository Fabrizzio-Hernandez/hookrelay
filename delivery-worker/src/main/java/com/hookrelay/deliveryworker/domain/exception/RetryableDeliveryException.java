package com.hookrelay.deliveryworker.domain.exception;

public class RetryableDeliveryException extends RuntimeException {

    public RetryableDeliveryException(String message) {
        super(message);
    }
}
