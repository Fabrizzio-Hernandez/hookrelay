import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { PageResult } from '../models/api.models';
import {
  DeliveryDetail,
  DeliveryMetricsSummary,
  DeliveryStatus,
  DeliverySummary,
  ReplayDeliveryResponse,
} from '../models/delivery.models';

export interface ListDeliveriesFilter {
  readonly status?: DeliveryStatus | null;
  readonly endpointId?: string | null;
  readonly page?: number;
  readonly size?: number;
}

@Injectable({ providedIn: 'root' })
export class DeliveriesApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1';

  list(filter: ListDeliveriesFilter = {}): Observable<PageResult<DeliverySummary>> {
    let params = new HttpParams()
      .set('page', filter.page ?? 0)
      .set('size', filter.size ?? 20);

    if (filter.status) {
      params = params.set('status', filter.status);
    }
    if (filter.endpointId) {
      params = params.set('endpointId', filter.endpointId);
    }

    return this.http.get<PageResult<DeliverySummary>>(`${this.baseUrl}/deliveries`, { params });
  }

  getDetail(id: string): Observable<DeliveryDetail> {
    return this.http.get<DeliveryDetail>(`${this.baseUrl}/deliveries/${id}`);
  }

  replay(id: string): Observable<ReplayDeliveryResponse> {
    return this.http.post<ReplayDeliveryResponse>(`${this.baseUrl}/deliveries/${id}/replay`, {});
  }

  getMetricsSummary(): Observable<DeliveryMetricsSummary> {
    return this.http.get<DeliveryMetricsSummary>(`${this.baseUrl}/metrics/summary`);
  }
}
