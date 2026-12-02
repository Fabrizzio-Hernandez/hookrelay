package com.hookrelay.deliveryworker.application.port.out;

import com.hookrelay.deliveryworker.domain.model.HttpDispatchRequest;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchResult;

public interface WebhookHttpClientPort {

    HttpDispatchResult dispatch(HttpDispatchRequest request);
}
