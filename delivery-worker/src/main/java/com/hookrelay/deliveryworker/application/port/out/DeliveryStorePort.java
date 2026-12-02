package com.hookrelay.deliveryworker.application.port.out;

import com.hookrelay.deliveryworker.domain.model.AttemptOutcome;
import com.hookrelay.deliveryworker.domain.model.DeliveryJob;
import com.hookrelay.deliveryworker.domain.model.DeliveryStatus;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface DeliveryStorePort {

    Optional<DeliveryJob> loadDeliveryJob(UUID deliveryId);

    /**
     * Persists the attempt row (computing attempt_number = currentAttemptCount + 1 monotonically)
     * and updates webhook_deliveries inside a single short DB transaction respecting @Version.
     *
     * @return the persisted monotonic attempt number, or 0 if delivery was already terminal.
     */
    int recordAttemptAndUpdateDelivery(UUID deliveryId, RecordAttemptCommand command);

    /**
     * Marks delivery as FAILED_PERMANENT without an HTTP attempt (e.g. endpoint deleted/disabled).
     */
    void markFailedPermanentWithoutAttempt(UUID deliveryId, String reason, Instant now);

    /**
     * Marks delivery as DEAD_LETTERED if it has not already reached SUCCEEDED or FAILED_PERMANENT.
     */
    boolean markDeadLetteredIfNotTerminal(UUID deliveryId, String reason, Instant now);

    record RecordAttemptCommand(
            long requestTimestamp,
            String signatureHeader,
            Integer httpStatus,
            String responseBodySnippet,
            String errorMessage,
            long durationMs,
            AttemptOutcome outcome,
            DeliveryStatus resultingStatus,
            Instant attemptedAt
    ) {
    }
}
