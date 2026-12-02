import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { EMPTY, finalize, interval, switchMap } from 'rxjs';
import { SandboxApiService } from '../../core/api/sandbox-api.service';
import { extractProblemMessage } from '../../core/models/api.models';
import {
  ReceivedWebhookRecord,
  SANDBOX_MODE_OPTIONS,
  SandboxBootstrapResponse,
  SandboxConfig,
  SandboxMode,
  SandboxTriggerResponse,
} from '../../core/models/sandbox.models';

const DEFAULT_PAYLOAD = JSON.stringify(
  {
    source: 'sandbox-ui',
    orderId: 'ord_demo_1042',
    amountCents: 4999,
    currency: 'EUR',
  },
  null,
  2,
);

@Component({
  selector: 'app-sandbox',
  imports: [FormsModule, DatePipe, RouterLink],
  templateUrl: './sandbox.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SandboxComponent implements OnInit {
  private readonly sandboxApi = inject(SandboxApiService);
  private readonly destroyRef = inject(DestroyRef);

  readonly modeOptions = SANDBOX_MODE_OPTIONS;

  // Bootstrap state
  readonly sandboxEndpoint = signal<SandboxBootstrapResponse | null>(null);
  readonly bootstrapping = signal(false);

  // Config / failure mode state
  readonly config = signal<SandboxConfig | null>(null);
  readonly timeoutDelayMs = signal<number>(6500);
  readonly updatingConfig = signal(false);

  // Trigger form state
  readonly eventType = signal('sandbox.test');
  readonly payloadText = signal(DEFAULT_PAYLOAD);
  readonly triggering = signal(false);
  readonly lastTrigger = signal<SandboxTriggerResponse | null>(null);

  // Received requests feed state
  readonly requests = signal<ReceivedWebhookRecord[]>([]);
  readonly loadingRequests = signal(false);
  readonly clearingRequests = signal(false);
  readonly autoRefresh = signal(false);

  // Banners
  readonly statusMessage = signal<string | null>(null);
  readonly errorMessage = signal<string | null>(null);

  readonly payloadJsonError = computed(() => {
    const raw = this.payloadText().trim();
    if (!raw) {
      return null;
    }
    try {
      JSON.parse(raw);
      return null;
    } catch {
      return 'Payload must be valid JSON.';
    }
  });

  constructor() {
    toObservable(this.autoRefresh)
      .pipe(
        switchMap((enabled) => (enabled ? interval(2000) : EMPTY)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(() => {
        this.loadRequests(true);
      });
  }

  ngOnInit(): void {
    this.loadConfig();
    this.loadRequests(false);
  }

  bootstrapSandbox(): void {
    if (this.bootstrapping()) {
      return;
    }
    this.bootstrapping.set(true);
    this.errorMessage.set(null);
    this.statusMessage.set(null);

    this.sandboxApi
      .bootstrap()
      .pipe(
        finalize(() => this.bootstrapping.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (endpoint) => {
          this.sandboxEndpoint.set(endpoint);
          this.statusMessage.set(
            endpoint.created
              ? `Sandbox endpoint created and registered at ${endpoint.targetUrl}.`
              : `Sandbox endpoint active and ready at ${endpoint.targetUrl}.`,
          );
        },
        error: (err: unknown) => {
          this.errorMessage.set(extractProblemMessage(err, 'Could not bootstrap sandbox endpoint.'));
        },
      });
  }

  selectMode(mode: SandboxMode): void {
    if (this.updatingConfig()) {
      return;
    }
    this.updatingConfig.set(true);
    this.errorMessage.set(null);

    const delay = mode === 'TIMEOUT' ? this.timeoutDelayMs() : undefined;
    this.sandboxApi
      .updateConfig({ mode, timeoutDelayMs: delay })
      .pipe(
        finalize(() => this.updatingConfig.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (updated) => {
          this.config.set(updated);
          this.timeoutDelayMs.set(updated.timeoutDelayMs);
          this.statusMessage.set(`Sandbox receiver mode switched to ${updated.mode}.`);
        },
        error: (err: unknown) => {
          this.errorMessage.set(extractProblemMessage(err, 'Could not update sandbox response mode.'));
        },
      });
  }

  applyTimeoutDelay(): void {
    const current = this.config();
    if (!current || current.mode !== 'TIMEOUT') {
      return;
    }
    this.selectMode('TIMEOUT');
  }

  resetDefaultPayload(): void {
    this.eventType.set('sandbox.test');
    this.payloadText.set(DEFAULT_PAYLOAD);
  }

  formatPayload(): void {
    const raw = this.payloadText().trim();
    if (!raw) {
      return;
    }
    try {
      this.payloadText.set(JSON.stringify(JSON.parse(raw), null, 2));
    } catch {
      // Inline validation message already shown
    }
  }

  triggerTestEvent(): void {
    if (this.triggering() || this.payloadJsonError()) {
      return;
    }
    this.triggering.set(true);
    this.errorMessage.set(null);
    this.statusMessage.set(null);

    const type = this.eventType().trim() || 'sandbox.test';
    const payload = this.payloadText().trim() || undefined;

    this.sandboxApi
      .trigger({ eventType: type, payload })
      .pipe(
        finalize(() => this.triggering.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.lastTrigger.set(res);
          this.statusMessage.set(
            `Event ${res.eventType} ingested (${res.deliveriesCreated} delivery queued).`,
          );
          this.loadRequests(true);
        },
        error: (err: unknown) => {
          this.errorMessage.set(extractProblemMessage(err, 'Could not trigger sandbox test event.'));
        },
      });
  }

  toggleAutoRefresh(): void {
    this.autoRefresh.update((v) => !v);
  }

  loadRequests(silent = false): void {
    if (!silent) {
      this.loadingRequests.set(true);
    }

    this.sandboxApi
      .listRequests()
      .pipe(
        finalize(() => this.loadingRequests.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (items) => this.requests.set(items),
        error: (err: unknown) => {
          if (!silent) {
            this.errorMessage.set(extractProblemMessage(err, 'Could not load sandbox requests.'));
          }
        },
      });
  }

  clearRequests(): void {
    if (this.clearingRequests()) {
      return;
    }
    this.clearingRequests.set(true);
    this.errorMessage.set(null);

    this.sandboxApi
      .clearRequests()
      .pipe(
        finalize(() => this.clearingRequests.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.requests.set([]);
          this.statusMessage.set('Sandbox request feed cleared.');
        },
        error: (err: unknown) => {
          this.errorMessage.set(extractProblemMessage(err, 'Could not clear sandbox request feed.'));
        },
      });
  }

  prettyPayload(raw: string): string {
    if (!raw) {
      return '';
    }
    try {
      return JSON.stringify(JSON.parse(raw), null, 2);
    } catch {
      return raw;
    }
  }

  statusColorClass(httpStatus: number): string {
    if (httpStatus >= 200 && httpStatus < 300) {
      return 'border-emerald-200 bg-emerald-100 text-emerald-800 dark:border-emerald-900 dark:bg-emerald-950/70 dark:text-emerald-300';
    }
    if (httpStatus === 429) {
      return 'border-amber-200 bg-amber-100 text-amber-800 dark:border-amber-900 dark:bg-amber-950/70 dark:text-amber-300';
    }
    return 'border-red-200 bg-red-100 text-red-800 dark:border-red-900 dark:bg-red-950/70 dark:text-red-300';
  }

  private loadConfig(): void {
    this.sandboxApi
      .getConfig()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (cfg) => {
          this.config.set(cfg);
          this.timeoutDelayMs.set(cfg.timeoutDelayMs);
        },
        error: (err: unknown) => {
          this.errorMessage.set(extractProblemMessage(err, 'Could not load sandbox configuration.'));
        },
      });
  }
}
