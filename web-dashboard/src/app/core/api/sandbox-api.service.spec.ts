import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SandboxApiService } from './sandbox-api.service';

describe('SandboxApiService', () => {
  let service: SandboxApiService;
  let httpTesting: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });

    service = TestBed.inject(SandboxApiService);
    httpTesting = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTesting.verify();
  });

  it('updates sandbox failure mode via PUT /api/v1/sandbox/config', () => {
    let activeMode = '';
    service.updateConfig({ mode: 'RATE_LIMIT_429' }).subscribe((cfg) => {
      activeMode = cfg.mode;
    });

    const req = httpTesting.expectOne('/api/v1/sandbox/config');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ mode: 'RATE_LIMIT_429' });
    req.flush({ mode: 'RATE_LIMIT_429', timeoutDelayMs: 6500 });
    expect(activeMode).toBe('RATE_LIMIT_429');
  });

  it('bootstraps sandbox target via POST /api/v1/sandbox/bootstrap', () => {
    let url = '';
    service.bootstrap().subscribe((res) => {
      url = res.targetUrl;
    });

    const req = httpTesting.expectOne('/api/v1/sandbox/bootstrap');
    expect(req.request.method).toBe('POST');
    req.flush({
      id: 'ep-sandbox',
      name: 'HookRelay Sandbox',
      targetUrl: 'http://event-api:8080/api/v1/sandbox/receive',
      eventTypes: ['sandbox.test'],
      enabled: true,
      created: true,
      createdAt: '2026-12-02T15:00:00Z',
      updatedAt: '2026-12-02T15:00:00Z',
    });
    expect(url).toBe('http://event-api:8080/api/v1/sandbox/receive');
  });

  it('triggers test event via POST /api/v1/sandbox/trigger and clears feed via DELETE', () => {
    service.trigger({ eventType: 'sandbox.test', payload: '{"ok":true}' }).subscribe();
    const trigReq = httpTesting.expectOne('/api/v1/sandbox/trigger');
    expect(trigReq.request.method).toBe('POST');
    expect(trigReq.request.body).toEqual({ eventType: 'sandbox.test', payload: '{"ok":true}' });
    trigReq.flush({
      eventId: 'evt-1',
      idempotencyKey: 'sandbox-1',
      sandboxEndpointId: 'ep-sandbox',
      eventType: 'sandbox.test',
      deliveriesCreated: 1,
    });

    service.clearRequests().subscribe();
    const delReq = httpTesting.expectOne('/api/v1/sandbox/requests');
    expect(delReq.request.method).toBe('DELETE');
    delReq.flush(null, { status: 204, statusText: 'No Content' });
  });
});
