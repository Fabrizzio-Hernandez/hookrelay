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
import { EMPTY, finalize, interval, switchMap } from 'rxjs';
import { DeliveriesApiService } from '../../core/api/deliveries-api.service';
import { EndpointsApiService } from '../../core/api/endpoints-api.service';
import { PageResult, extractProblemMessage } from '../../core/models/api.models';
import {
  AttemptOutcome,
  DELIVERY_STATUSES,
  DeliveryDetail,
  DeliveryMetricsSummary,
  DeliveryStatus,
  DeliverySummary,
} from '../../core/models/delivery.models';
import { WebhookEndpoint } from '../../core/models/endpoint.models';

@Component({
  selector: 'app-deliveries',
  imports: [FormsModule, DatePipe],
  templateUrl: './deliveries.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DeliveriesComponent implements OnInit {
  private readonly deliveriesApi = inject(DeliveriesApiService);
  private readonly endpointsApi = inject(EndpointsApiService);
  private readonly destroyRef = inject(DestroyRef);

  readonly statuses = DELIVERY_STATUSES;
  readonly pageSize = 15;

  // Filters & controls
  readonly selectedStatus = signal<DeliveryStatus | ''>('');
  readonly selectedEndpointId = signal<string>('');
  readonly currentPage = signal(0);
  readonly autoRefresh = signal(false);

  // Data
  readonly metrics = signal<DeliveryMetricsSummary | null>(null);
  readonly endpoints = signal<WebhookEndpoint[]>([]);
  readonly deliveriesPage = signal<PageResult<DeliverySummary> | null>(null);
  readonly loadingList = signal(false);
  readonly listError = signal<string | null>(null);

  // Detail inspector
  readonly selectedDeliveryId = signal<string | null>(null);
  readonly selectedDetail = signal<DeliveryDetail | null>(null);
  readonly loadingDetail = signal(false);
  readonly detailError = signal<string | null>(null);
  readonly replaying = signal(false);
  readonly replayNotice = signal<string | null>(null);
  readonly payloadCopied = signal(false);

  readonly formattedPayload = computed(() => {
    const raw = this.selectedDetail()?.payload;
    if (raw === undefined || raw === null) {
      return '';
    }
    try {
      return JSON.stringify(JSON.parse(raw), null, 2);
    } catch {
      return raw;
    }
  });

  readonly canReplaySelected = computed(() => {
    const status = this.selectedDetail()?.summary.status;
    if (!status) {
      return false;
    }
    return status !== 'PENDING' && status !== 'IN_PROGRESS';
  });

  constructor() {
    toObservable(this.autoRefresh)
      .pipe(
        switchMap((enabled) => (enabled ? interval(2000) : EMPTY)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(() => {
        this.refreshAll(true);
      });
  }

  ngOnInit(): void {
    this.loadEndpointsForFilter();
    this.refreshAll(false);
  }

  onStatusFilterChange(value: string): void {
    this.selectedStatus.set((value as DeliveryStatus) || '');
    this.currentPage.set(0);
    this.loadDeliveries(false);
  }

  onEndpointFilterChange(value: string): void {
    this.selectedEndpointId.set(value);
    this.currentPage.set(0);
    this.loadDeliveries(false);
  }

  clearFilters(): void {
    this.selectedStatus.set('');
    this.selectedEndpointId.set('');
    this.currentPage.set(0);
    this.loadDeliveries(false);
  }

  toggleAutoRefresh(): void {
    this.autoRefresh.update((v) => !v);
  }

  goToPage(page: number): void {
    const total = this.deliveriesPage()?.totalPages ?? 0;
    if (page < 0 || (total > 0 && page >= total)) {
      return;
    }
    this.currentPage.set(page);
    this.loadDeliveries(false);
  }

  selectDelivery(delivery: DeliverySummary): void {
    this.selectedDeliveryId.set(delivery.id);
    this.replayNotice.set(null);
    this.detailError.set(null);
    this.payloadCopied.set(false);
    this.loadDetail(delivery.id, false);
  }

  closeDetail(): void {
    this.selectedDeliveryId.set(null);
    this.selectedDetail.set(null);
    this.detailError.set(null);
    this.replayNotice.set(null);
  }

  replaySelected(): void {
    const detail = this.selectedDetail();
    if (!detail || !this.canReplaySelected() || this.replaying()) {
      return;
    }

    this.replaying.set(true);
    this.detailError.set(null);
    this.replayNotice.set(null);

    this.deliveriesApi
      .replay(detail.summary.id)
      .pipe(
        finalize(() => this.replaying.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.replayNotice.set(
            `Replay queued (status: ${res.status}, retry budget up to ${res.maxAttempts} attempts).`,
          );
          this.refreshAll(true);
        },
        error: (err: unknown) => {
          this.detailError.set(extractProblemMessage(err, 'Failed to replay delivery.'));
        },
      });
  }

  async copyPayload(): Promise<void> {
    const text = this.formattedPayload();
    if (!text) {
      return;
    }
    try {
      await navigator.clipboard.writeText(text);
      this.payloadCopied.set(true);
      setTimeout(() => this.payloadCopied.set(false), 1800);
    } catch {
      this.payloadCopied.set(false);
    }
  }

  refreshAll(silent = false): void {
    this.loadMetrics();
    this.loadDeliveries(silent);
    const activeId = this.selectedDeliveryId();
    if (activeId) {
      this.loadDetail(activeId, true);
    }
  }

  statusBadgeClass(status: DeliveryStatus): string {
    switch (status) {
      case 'SUCCEEDED':
        return 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/70 dark:text-emerald-300 border-emerald-200 dark:border-emerald-900';
      case 'RETRYING':
        return 'bg-amber-100 text-amber-800 dark:bg-amber-950/70 dark:text-amber-300 border-amber-200 dark:border-amber-900';
      case 'DEAD_LETTERED':
        return 'bg-rose-100 text-rose-800 dark:bg-rose-950/70 dark:text-rose-300 border-rose-200 dark:border-rose-900';
      case 'FAILED_PERMANENT':
        return 'bg-red-100 text-red-800 dark:bg-red-950/70 dark:text-red-300 border-red-200 dark:border-red-900';
      case 'IN_PROGRESS':
        return 'bg-sky-100 text-sky-800 dark:bg-sky-950/70 dark:text-sky-300 border-sky-200 dark:border-sky-900';
      case 'PENDING':
      default:
        return 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300 border-slate-200 dark:border-slate-700';
    }
  }

  outcomeBadgeClass(outcome: AttemptOutcome): string {
    switch (outcome) {
      case 'SUCCESS':
        return 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/70 dark:text-emerald-300';
      case 'RETRYABLE_FAILURE':
        return 'bg-amber-100 text-amber-800 dark:bg-amber-950/70 dark:text-amber-300';
      case 'TIMEOUT':
        return 'bg-orange-100 text-orange-800 dark:bg-orange-950/70 dark:text-orange-300';
      case 'NON_RETRYABLE_FAILURE':
      default:
        return 'bg-red-100 text-red-800 dark:bg-red-950/70 dark:text-red-300';
    }
  }

  private loadMetrics(): void {
    this.deliveriesApi
      .getMetricsSummary()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (summary) => this.metrics.set(summary),
        error: () => {
          // Keep last metrics snapshot on transient polling error
        },
      });
  }

  private loadEndpointsForFilter(): void {
    this.endpointsApi
      .list(0, 100)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (page) => this.endpoints.set(page.content),
        error: () => {
          // Non-blocking filter dropdown
        },
      });
  }

  private loadDeliveries(silent: boolean): void {
    if (!silent) {
      this.loadingList.set(true);
    }
    this.listError.set(null);

    this.deliveriesApi
      .list({
        status: this.selectedStatus() || null,
        endpointId: this.selectedEndpointId() || null,
        page: this.currentPage(),
        size: this.pageSize,
      })
      .pipe(
        finalize(() => this.loadingList.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (page) => this.deliveriesPage.set(page),
        error: (err: unknown) => {
          this.listError.set(extractProblemMessage(err, 'Could not load deliveries.'));
        },
      });
  }

  private loadDetail(id: string, silent: boolean): void {
    if (!silent) {
      this.loadingDetail.set(true);
    }

    this.deliveriesApi
      .getDetail(id)
      .pipe(
        finalize(() => this.loadingDetail.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (detail) => {
          if (this.selectedDeliveryId() === id) {
            this.selectedDetail.set(detail);
          }
        },
        error: (err: unknown) => {
          if (this.selectedDeliveryId() === id) {
            this.detailError.set(extractProblemMessage(err, 'Could not load delivery detail.'));
          }
        },
      });
  }
}
