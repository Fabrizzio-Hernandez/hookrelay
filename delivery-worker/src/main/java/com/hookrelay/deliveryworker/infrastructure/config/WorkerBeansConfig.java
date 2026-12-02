package com.hookrelay.deliveryworker.infrastructure.config;

import com.hookrelay.deliveryworker.application.DeliverWebhookService;
import com.hookrelay.deliveryworker.application.HandleDeadLetterService;
import com.hookrelay.deliveryworker.application.port.in.DeliverWebhookUseCase;
import com.hookrelay.deliveryworker.application.port.in.HandleDeadLetterUseCase;
import com.hookrelay.deliveryworker.application.port.out.DeliveryMetricsPort;
import com.hookrelay.deliveryworker.application.port.out.DeliveryStorePort;
import com.hookrelay.deliveryworker.application.port.out.WebhookHttpClientPort;
import com.hookrelay.deliveryworker.domain.service.DeliveryOutcomeClassifier;
import com.hookrelay.deliveryworker.domain.service.HmacSigner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

@Configuration
public class WorkerBeansConfig {

    @Bean
    Clock systemClock() {
        return Clock.systemUTC();
    }

    @Bean
    HmacSigner hmacSigner() {
        return new HmacSigner();
    }

    @Bean
    DeliveryOutcomeClassifier deliveryOutcomeClassifier() {
        return new DeliveryOutcomeClassifier();
    }

    @Bean
    RestClient webhookRestClient(RestClient.Builder builder, WorkerProperties properties) {
        HttpClient jdkClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.http().connectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(jdkClient);
        requestFactory.setReadTimeout(Duration.ofMillis(properties.http().readTimeoutMs()));

        return builder
                .requestFactory(requestFactory)
                .build();
    }

    @Bean
    DeliverWebhookUseCase deliverWebhookUseCase(
            DeliveryStorePort deliveryStore,
            WebhookHttpClientPort httpClient,
            DeliveryMetricsPort metrics,
            HmacSigner hmacSigner,
            DeliveryOutcomeClassifier classifier,
            Clock clock
    ) {
        return new DeliverWebhookService(deliveryStore, httpClient, metrics, hmacSigner, classifier, clock);
    }

    @Bean
    HandleDeadLetterUseCase handleDeadLetterUseCase(
            DeliveryStorePort deliveryStore,
            DeliveryMetricsPort metrics,
            Clock clock
    ) {
        return new HandleDeadLetterService(deliveryStore, metrics, clock);
    }
}
