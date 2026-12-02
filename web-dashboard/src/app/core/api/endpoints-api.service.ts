import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { PageResult } from '../models/api.models';
import {
  CreateEndpointRequest,
  UpdateEndpointRequest,
  WebhookEndpoint,
  WebhookEndpointWithSecret,
} from '../models/endpoint.models';

@Injectable({ providedIn: 'root' })
export class EndpointsApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/endpoints';

  list(page = 0, size = 20): Observable<PageResult<WebhookEndpoint>> {
    const params = new HttpParams().set('page', page).set('size', size);
    return this.http.get<PageResult<WebhookEndpoint>>(this.baseUrl, { params });
  }

  getById(id: string): Observable<WebhookEndpoint> {
    return this.http.get<WebhookEndpoint>(`${this.baseUrl}/${id}`);
  }

  create(request: CreateEndpointRequest): Observable<WebhookEndpointWithSecret> {
    return this.http.post<WebhookEndpointWithSecret>(this.baseUrl, request);
  }

  update(id: string, request: UpdateEndpointRequest): Observable<WebhookEndpoint> {
    return this.http.patch<WebhookEndpoint>(`${this.baseUrl}/${id}`, request);
  }

  rotateSecret(id: string): Observable<WebhookEndpointWithSecret> {
    return this.http.post<WebhookEndpointWithSecret>(`${this.baseUrl}/${id}/rotate-secret`, {});
  }

  softDelete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/${id}`);
  }
}
