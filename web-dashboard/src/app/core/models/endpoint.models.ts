export interface WebhookEndpoint {
  readonly id: string;
  readonly name: string;
  readonly targetUrl: string;
  readonly eventTypes: string[];
  readonly enabled: boolean;
  readonly createdAt: string;
  readonly updatedAt: string;
}

/** Returned ONLY by POST /api/v1/endpoints and POST /api/v1/endpoints/{id}/rotate-secret. */
export interface WebhookEndpointWithSecret extends WebhookEndpoint {
  readonly signingSecret: string;
}

export interface CreateEndpointRequest {
  readonly name: string;
  readonly targetUrl: string;
  readonly eventTypes?: string[];
}

export interface UpdateEndpointRequest {
  readonly name?: string;
  readonly targetUrl?: string;
  readonly eventTypes?: string[];
  readonly enabled?: boolean;
}
