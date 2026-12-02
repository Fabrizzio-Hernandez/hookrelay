import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SandboxComponent } from './sandbox.component';

describe('SandboxComponent', () => {
  let fixture: ComponentFixture<SandboxComponent>;
  let component: SandboxComponent;
  let httpTesting: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [SandboxComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    httpTesting = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(SandboxComponent);
    component = fixture.componentInstance;
  });

  afterEach(() => {
    httpTesting.verify();
  });

  it('loads sandbox config and received requests with HMAC validity badges on init', () => {
    fixture.detectChanges();

    httpTesting.expectOne('/api/v1/sandbox/config').flush({
      mode: 'OK_200',
      timeoutDelayMs: 6500,
    });
    httpTesting.expectOne('/api/v1/sandbox/requests').flush([
      {
        id: 'rec-1',
        receivedAt: '2026-12-02T15:00:00Z',
        deliveryId: 'del-101',
        eventId: 'evt-101',
        timestampHeader: '1764687600',
        signatureHeader: 'v1=abcdef123456',
        signatureValid: true,
        payload: '{"source":"sandbox"}',
        appliedMode: 'OK_200',
        respondedStatus: 200,
      },
      {
        id: 'rec-2',
        receivedAt: '2026-12-02T14:59:00Z',
        deliveryId: 'del-100',
        eventId: 'evt-100',
        timestampHeader: '1764687540',
        signatureHeader: 'v1=bad',
        signatureValid: false,
        payload: '{"source":"tampered"}',
        appliedMode: 'ERROR_500',
        respondedStatus: 500,
      },
    ]);

    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Active: OK_200');
    expect(text).toContain('HMAC Valid');
    expect(text).toContain('HMAC Invalid');
    expect(text).toContain('del-101');
    expect(text).toContain('v1=abcdef123456');
  });

  it('bootstraps sandbox target, switches mode, triggers an event, and clears requests', () => {
    fixture.detectChanges();
    httpTesting.expectOne('/api/v1/sandbox/config').flush({ mode: 'OK_200', timeoutDelayMs: 6500 });
    httpTesting.expectOne('/api/v1/sandbox/requests').flush([]);

    // 1. Bootstrap
    component.bootstrapSandbox();
    const bootstrapReq = httpTesting.expectOne('/api/v1/sandbox/bootstrap');
    expect(bootstrapReq.request.method).toBe('POST');
    bootstrapReq.flush({
      id: 'ep-sbx',
      name: 'HookRelay Sandbox',
      targetUrl: 'http://event-api:8080/api/v1/sandbox/receive',
      eventTypes: ['sandbox.test'],
      enabled: true,
      created: true,
      createdAt: '2026-12-02T15:00:00Z',
      updatedAt: '2026-12-02T15:00:00Z',
    });
    expect(component.sandboxEndpoint()?.targetUrl).toBe('http://event-api:8080/api/v1/sandbox/receive');

    // 2. Switch mode to ERROR_500
    component.selectMode('ERROR_500');
    const modeReq = httpTesting.expectOne('/api/v1/sandbox/config');
    expect(modeReq.request.method).toBe('PUT');
    expect(modeReq.request.body).toEqual({ mode: 'ERROR_500', timeoutDelayMs: undefined });
    modeReq.flush({ mode: 'ERROR_500', timeoutDelayMs: 6500 });
    expect(component.config()?.mode).toBe('ERROR_500');

    // 3. Trigger event
    component.triggerTestEvent();
    const trigReq = httpTesting.expectOne('/api/v1/sandbox/trigger');
    expect(trigReq.request.method).toBe('POST');
    trigReq.flush({
      eventId: 'evt-999',
      idempotencyKey: 'sandbox-999',
      sandboxEndpointId: 'ep-sbx',
      eventType: 'sandbox.test',
      deliveriesCreated: 1,
    });
    // Trigger immediately refreshes the received feed
    httpTesting.expectOne('/api/v1/sandbox/requests').flush([
      {
        id: 'rec-99',
        receivedAt: '2026-12-02T15:01:00Z',
        deliveryId: 'del-999',
        eventId: 'evt-999',
        timestampHeader: '1764687660',
        signatureHeader: 'v1=sig999',
        signatureValid: true,
        payload: '{"source":"sandbox-ui"}',
        appliedMode: 'ERROR_500',
        respondedStatus: 500,
      },
    ]);
    expect(component.lastTrigger()?.eventId).toBe('evt-999');
    expect(component.requests().length).toBe(1);

    // 4. Clear feed
    component.clearRequests();
    const delReq = httpTesting.expectOne('/api/v1/sandbox/requests');
    expect(delReq.request.method).toBe('DELETE');
    delReq.flush(null, { status: 204, statusText: 'No Content' });
    expect(component.requests()).toEqual([]);
  });
});
