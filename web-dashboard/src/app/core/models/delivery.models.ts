export type DeliveryStatus =
  | 'PENDING'
  | 'IN_PROGRESS'
  | 'SUCCEEDED'
  | 'RETRYING'
  | 'DEAD_LETTERED'
  | 'FAILED_PERMANENT';

export type AttemptOutcome =
  | 'SUCCESS'
  | 'RETRYABLE_FAILURE'
  | 'NON_RETRYABLE_FAILURE'
  | 'TIMEOUT';

export const DELIVERY_STATUSES: readonly DeliveryStatus[] = [
  'PENDING',
  'IN_PROGRESS',
  'SUCCEEDED',
  'RETRYING',
  'DEAD_LETTERED',
  'FAILED_PERMANENT',
] as const;

export interface DeliverySummary {
  readonly id: string;
  readonly eventId: string;
  readonly eventType: string;
  readonly endpointId: string;
  readonly endpointName: string;
  readonly endpointTargetUrl: string;
  readonly status: DeliveryStatus;
  readonly attemptCount: number;
  readonly maxAttempts: number;
  readonly lastHttpStatus: number | null;
  readonly lastError: string | null;
  readonly nextAttemptAt: string | null;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export interface DeliveryAttempt {
  readonly id: string;
  readonly deliveryId: string;
  readonly attemptNumber: number;
  readonly requestTimestamp: number;
  readonly signatureHeader: string;
  readonly httpStatus: number | null;
  readonly responseBodySnippet: string | null;
  readonly errorMessage: string | null;
  readonly durationMs: number;
  readonly outcome: AttemptOutcome;
  readonly attemptedAt: string;
}

export interface DeliveryDetail {
  readonly summary: DeliverySummary;
  readonly payload: string;
  readonly attempts: DeliveryAttempt[];
}

export interface DeliveryMetricsSummary {
  readonly total: number;
  readonly pending: number;
  readonly inProgress: number;
  readonly retrying: number;
  readonly succeeded: number;
  readonly deadLettered: number;
  readonly failedPermanent: number;
}

export interface ReplayDeliveryResponse {
  readonly deliveryId: string;
  readonly status: DeliveryStatus;
  readonly attemptCount: number;
  readonly maxAttempts: number;
  readonly updatedAt: string;
}
