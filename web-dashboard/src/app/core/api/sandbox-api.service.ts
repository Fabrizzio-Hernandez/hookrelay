import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ReceivedWebhookRecord,
  SandboxBootstrapResponse,
  SandboxConfig,
  SandboxConfigRequest,
  SandboxTriggerRequest,
  SandboxTriggerResponse,
} from '../models/sandbox.models';

@Injectable({ providedIn: 'root' })
export class SandboxApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/sandbox';

  getConfig(): Observable<SandboxConfig> {
    return this.http.get<SandboxConfig>(`${this.baseUrl}/config`);
  }

  updateConfig(request: SandboxConfigRequest): Observable<SandboxConfig> {
    return this.http.put<SandboxConfig>(`${this.baseUrl}/config`, request);
  }

  bootstrap(): Observable<SandboxBootstrapResponse> {
    return this.http.post<SandboxBootstrapResponse>(`${this.baseUrl}/bootstrap`, {});
  }

  trigger(request?: SandboxTriggerRequest): Observable<SandboxTriggerResponse> {
    return this.http.post<SandboxTriggerResponse>(`${this.baseUrl}/trigger`, request ?? {});
  }

  listRequests(): Observable<ReceivedWebhookRecord[]> {
    return this.http.get<ReceivedWebhookRecord[]>(`${this.baseUrl}/requests`);
  }

  clearRequests(): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/requests`);
  }
}
