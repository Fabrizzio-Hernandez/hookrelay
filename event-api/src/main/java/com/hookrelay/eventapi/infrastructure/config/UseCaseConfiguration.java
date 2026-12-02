package com.hookrelay.eventapi.infrastructure.config;

import com.hookrelay.eventapi.application.IngestEventService;
import com.hookrelay.eventapi.application.ManageEndpointService;
import com.hookrelay.eventapi.application.OutboxRelayService;
import com.hookrelay.eventapi.application.QueryDeliveryService;
import com.hookrelay.eventapi.application.ReplayDeliveryService;
import com.hookrelay.eventapi.application.port.in.IngestEventUseCase;
import com.hookrelay.eventapi.application.port.in.ManageEndpointUseCase;
import com.hookrelay.eventapi.application.port.in.QueryDeliveryUseCase;
import com.hookrelay.eventapi.application.port.in.RelayOutboxUseCase;
import com.hookrelay.eventapi.application.port.in.ReplayDeliveryUseCase;
import com.hookrelay.eventapi.application.port.out.EventPublisherPort;
import com.hookrelay.eventapi.application.port.out.OutboxEventRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookDeliveryRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookEndpointRepositoryPort;
import com.hookrelay.eventapi.application.port.out.WebhookEventRepositoryPort;
import com.hookrelay.eventapi.domain.model.DeliveryDetailView;
import com.hookrelay.eventapi.domain.model.DeliveryMetricsSummary;
import com.hookrelay.eventapi.domain.model.DeliveryStatus;
import com.hookrelay.eventapi.domain.model.DeliverySummaryView;
import com.hookrelay.eventapi.domain.model.PageResult;
import com.hookrelay.eventapi.domain.model.WebhookDelivery;
import com.hookrelay.eventapi.domain.model.WebhookEndpoint;
import com.hookrelay.eventapi.domain.service.HmacSignatureService;
import com.hookrelay.eventapi.domain.service.SecretGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.UUID;

@Configuration
public class UseCaseConfiguration {

    @Bean
    Clock systemClock() {
        return Clock.systemUTC();
    }

    @Bean
    SecretGenerator secretGenerator() {
        return new SecretGenerator();
    }

    @Bean
    HmacSignatureService hmacSignatureService() {
        return new HmacSignatureService();
    }

    @Bean
    ManageEndpointUseCase manageEndpointUseCase(
            WebhookEndpointRepositoryPort endpointRepository,
            SecretGenerator secretGenerator,
            Clock clock,
            TransactionTemplate transactionTemplate
    ) {
        ManageEndpointService delegate = new ManageEndpointService(endpointRepository, secretGenerator, clock);
        return new ManageEndpointUseCase() {
            @Override
            public WebhookEndpoint create(CreateEndpointCommand command) {
                return transactionTemplate.execute(status -> delegate.create(command));
            }

            @Override
            public PageResult<WebhookEndpoint> listActive(int page, int size) {
                return delegate.listActive(page, size);
            }

            @Override
            public WebhookEndpoint getActiveById(UUID id) {
                return delegate.getActiveById(id);
            }

            @Override
            public WebhookEndpoint update(UUID id, UpdateEndpointCommand command) {
                return transactionTemplate.execute(status -> delegate.update(id, command));
            }

            @Override
            public WebhookEndpoint rotateSecret(UUID id) {
                return transactionTemplate.execute(status -> delegate.rotateSecret(id));
            }

            @Override
            public void softDelete(UUID id) {
                transactionTemplate.executeWithoutResult(status -> delegate.softDelete(id));
            }
        };
    }

    @Bean
    IngestEventUseCase ingestEventUseCase(
            WebhookEventRepositoryPort eventRepository,
            WebhookEndpointRepositoryPort endpointRepository,
            WebhookDeliveryRepositoryPort deliveryRepository,
            OutboxEventRepositoryPort outboxRepository,
            HookRelayProperties properties,
            Clock clock,
            TransactionTemplate transactionTemplate
    ) {
        IngestEventService delegate = new IngestEventService(
                eventRepository,
                endpointRepository,
                deliveryRepository,
                outboxRepository,
                properties.kafka().deliveriesTopic(),
                properties.delivery().defaultMaxAttempts(),
                clock
        );
        return command -> transactionTemplate.execute(status -> delegate.ingest(command));
    }

    @Bean
    QueryDeliveryUseCase queryDeliveryUseCase(WebhookDeliveryRepositoryPort deliveryRepository) {
        QueryDeliveryService delegate = new QueryDeliveryService(deliveryRepository);
        return new QueryDeliveryUseCase() {
            @Override
            public PageResult<DeliverySummaryView> listDeliveries(DeliveryStatus status, UUID endpointId, int page, int size) {
                return delegate.listDeliveries(status, endpointId, page, size);
            }

            @Override
            public DeliveryDetailView getDeliveryDetail(UUID deliveryId) {
                return delegate.getDeliveryDetail(deliveryId);
            }

            @Override
            public DeliveryMetricsSummary getMetricsSummary() {
                return delegate.getMetricsSummary();
            }
        };
    }

    @Bean
    ReplayDeliveryUseCase replayDeliveryUseCase(
            WebhookDeliveryRepositoryPort deliveryRepository,
            WebhookEndpointRepositoryPort endpointRepository,
            OutboxEventRepositoryPort outboxRepository,
            HookRelayProperties properties,
            Clock clock,
            TransactionTemplate transactionTemplate
    ) {
        ReplayDeliveryService delegate = new ReplayDeliveryService(
                deliveryRepository,
                endpointRepository,
                outboxRepository,
                properties.kafka().deliveriesTopic(),
                properties.delivery().defaultMaxAttempts(),
                clock
        );
        return deliveryId -> transactionTemplate.execute(status -> delegate.replay(deliveryId));
    }

    @Bean
    RelayOutboxUseCase relayOutboxUseCase(
            OutboxEventRepositoryPort outboxRepository,
            EventPublisherPort eventPublisher,
            HookRelayProperties properties,
            Clock clock,
            TransactionTemplate transactionTemplate
    ) {
        OutboxRelayService delegate = new OutboxRelayService(
                outboxRepository,
                eventPublisher,
                properties.outbox().batchSize(),
                properties.outbox().maxRetries(),
                clock
        );
        return () -> {
            Integer published = transactionTemplate.execute(status -> delegate.relayPendingBatch());
            return published != null ? published : 0;
        };
    }
}
