import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { DeliveriesApiService } from './deliveries-api.service';

describe('DeliveriesApiService', () => {
  let service: DeliveriesApiService;
  let httpTesting: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });

    service = TestBed.inject(DeliveriesApiService);
    httpTesting = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTesting.verify();
  });

  it('passes status, endpointId, and pagination params when listing deliveries', () => {
    service
      .list({ status: 'RETRYING', endpointId: 'ep-1', page: 2, size: 15 })
      .subscribe();

    const req = httpTesting.expectOne(
      (r) =>
        r.url === '/api/v1/deliveries' &&
        r.params.get('status') === 'RETRYING' &&
        r.params.get('endpointId') === 'ep-1' &&
        r.params.get('page') === '2' &&
        r.params.get('size') === '15',
    );
    expect(req.request.method).toBe('GET');
    req.flush({ content: [], page: 2, size: 15, totalElements: 0, totalPages: 0 });
  });

  it('fetches metrics summary from /api/v1/metrics/summary', () => {
    let total = -1;
    service.getMetricsSummary().subscribe((res) => {
      total = res.total;
    });

    const req = httpTesting.expectOne('/api/v1/metrics/summary');
    expect(req.request.method).toBe('GET');
    req.flush({
      total: 12,
      pending: 1,
      inProgress: 0,
      retrying: 2,
      succeeded: 8,
      deadLettered: 1,
      failedPermanent: 0,
    });
    expect(total).toBe(12);
  });

  it('posts manual replay to /api/v1/deliveries/{id}/replay', () => {
    let status = '';
    service.replay('del-42').subscribe((res) => {
      status = res.status;
    });

    const req = httpTesting.expectOne('/api/v1/deliveries/del-42/replay');
    expect(req.request.method).toBe('POST');
    req.flush({
      deliveryId: 'del-42',
      status: 'PENDING',
      attemptCount: 5,
      maxAttempts: 10,
      updatedAt: '2026-12-02T15:00:00Z',
    });
    expect(status).toBe('PENDING');
  });
});
