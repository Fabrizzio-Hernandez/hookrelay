export type SandboxMode = 'OK_200' | 'ERROR_500' | 'RATE_LIMIT_429' | 'TIMEOUT';

export interface SandboxModeOption {
  readonly mode: SandboxMode;
  readonly label: string;
  readonly httpLabel: string;
  readonly description: string;
}

export const SANDBOX_MODE_OPTIONS: readonly SandboxModeOption[] = [
  {
    mode: 'OK_200',
    label: '200 OK',
    httpLabel: 'HTTP 200',
    description: 'Acknowledge immediately. Delivery transitions to SUCCEEDED.',
  },
  {
    mode: 'ERROR_500',
    label: '500 Server Error',
    httpLabel: 'HTTP 500',
    description: 'Retryable failure. Triggers exponential backoff retries and DLT.',
  },
  {
    mode: 'RATE_LIMIT_429',
    label: '429 Rate Limit',
    httpLabel: 'HTTP 429',
    description: 'Simulates Retry-After throttling. Retried automatically by worker.',
  },
  {
    mode: 'TIMEOUT',
    label: 'Timeout',
    httpLabel: 'HTTP 504 / Delay',
    description: 'Delays response beyond RestClient read timeout to exercise timeout retries.',
  },
] as const;

export interface SandboxConfig {
  readonly mode: SandboxMode;
  readonly timeoutDelayMs: number;
}

export interface SandboxConfigRequest {
  readonly mode: SandboxMode;
  readonly timeoutDelayMs?: number;
}

export interface SandboxBootstrapResponse {
  readonly id: string;
  readonly name: string;
  readonly targetUrl: string;
  readonly eventTypes: string[];
  readonly enabled: boolean;
  readonly created: boolean;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export interface SandboxTriggerRequest {
  readonly eventType?: string;
  readonly payload?: string;
}

export interface SandboxTriggerResponse {
  readonly eventId: string;
  readonly idempotencyKey: string;
  readonly sandboxEndpointId: string;
  readonly eventType: string;
  readonly deliveriesCreated: number;
}

export interface ReceivedWebhookRecord {
  readonly id: string;
  readonly receivedAt: string;
  readonly deliveryId: string | null;
  readonly eventId: string | null;
  readonly timestampHeader: string | null;
  readonly signatureHeader: string | null;
  readonly signatureValid: boolean;
  readonly payload: string;
  readonly appliedMode: SandboxMode;
  readonly respondedStatus: number;
}
