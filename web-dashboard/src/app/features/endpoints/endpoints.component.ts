import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  OnInit,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { EndpointsApiService } from '../../core/api/endpoints-api.service';
import { PageResult, extractProblemMessage } from '../../core/models/api.models';
import {
  WebhookEndpoint,
  WebhookEndpointWithSecret,
} from '../../core/models/endpoint.models';

@Component({
  selector: 'app-endpoints',
  imports: [FormsModule, DatePipe],
  templateUrl: './endpoints.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EndpointsComponent implements OnInit {
  private readonly endpointsApi = inject(EndpointsApiService);
  private readonly destroyRef = inject(DestroyRef);

  private readonly formDialog = viewChild<ElementRef<HTMLDialogElement>>('endpointFormDialog');
  private readonly secretDialog = viewChild<ElementRef<HTMLDialogElement>>('secretRevealDialog');
  private readonly deleteDialog = viewChild<ElementRef<HTMLDialogElement>>('deleteConfirmDialog');

  readonly pageSize = 15;
  readonly currentPage = signal(0);
  readonly endpointsPage = signal<PageResult<WebhookEndpoint> | null>(null);
  readonly loading = signal(false);
  readonly listError = signal<string | null>(null);
  readonly busyEndpointId = signal<string | null>(null);

  // Create / Edit form state
  readonly editingEndpoint = signal<WebhookEndpoint | null>(null);
  readonly formName = signal('');
  readonly formTargetUrl = signal('');
  readonly formEventTypes = signal('*');
  readonly formEnabled = signal(true);
  readonly formSubmitted = signal(false);
  readonly savingForm = signal(false);
  readonly formError = signal<string | null>(null);

  // One-time secret reveal state
  readonly revealedSecret = signal<{ endpointName: string; secret: string; action: 'created' | 'rotated' } | null>(
    null,
  );
  readonly secretCopied = signal(false);

  // Delete confirmation state
  readonly pendingDeleteEndpoint = signal<WebhookEndpoint | null>(null);
  readonly deleting = signal(false);
  readonly deleteError = signal<string | null>(null);

  ngOnInit(): void {
    this.loadEndpoints();
  }

  loadEndpoints(): void {
    this.loading.set(true);
    this.listError.set(null);

    this.endpointsApi
      .list(this.currentPage(), this.pageSize)
      .pipe(
        finalize(() => this.loading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (page) => this.endpointsPage.set(page),
        error: (err: unknown) => {
          this.listError.set(extractProblemMessage(err, 'Could not load webhook endpoints.'));
        },
      });
  }

  goToPage(page: number): void {
    const total = this.endpointsPage()?.totalPages ?? 0;
    if (page < 0 || (total > 0 && page >= total)) {
      return;
    }
    this.currentPage.set(page);
    this.loadEndpoints();
  }

  openCreateModal(): void {
    this.editingEndpoint.set(null);
    this.formName.set('');
    this.formTargetUrl.set('');
    this.formEventTypes.set('*');
    this.formEnabled.set(true);
    this.formSubmitted.set(false);
    this.formError.set(null);
    this.formDialog()?.nativeElement.showModal();
  }

  openEditModal(endpoint: WebhookEndpoint): void {
    this.editingEndpoint.set(endpoint);
    this.formName.set(endpoint.name);
    this.formTargetUrl.set(endpoint.targetUrl);
    this.formEventTypes.set(endpoint.eventTypes.join(', '));
    this.formEnabled.set(endpoint.enabled);
    this.formSubmitted.set(false);
    this.formError.set(null);
    this.formDialog()?.nativeElement.showModal();
  }

  closeFormModal(): void {
    const dialog = this.formDialog()?.nativeElement;
    if (dialog?.open) {
      dialog.close();
      dialog.returnValue = '';
    }
  }

  onFormDialogClose(): void {
    const dialog = this.formDialog()?.nativeElement;
    if (dialog) {
      dialog.returnValue = '';
    }
  }

  submitEndpointForm(): void {
    this.formSubmitted.set(true);
    const name = this.formName().trim();
    const targetUrl = this.formTargetUrl().trim();
    if (!name || !targetUrl || this.savingForm()) {
      return;
    }

    const parsedEventTypes = this.parseEventTypes(this.formEventTypes());
    this.savingForm.set(true);
    this.formError.set(null);

    const editing = this.editingEndpoint();
    if (editing) {
      this.endpointsApi
        .update(editing.id, {
          name,
          targetUrl,
          eventTypes: parsedEventTypes,
          enabled: this.formEnabled(),
        })
        .pipe(
          finalize(() => this.savingForm.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: () => {
            this.closeFormModal();
            this.loadEndpoints();
          },
          error: (err: unknown) => {
            this.formError.set(extractProblemMessage(err, 'Failed to update endpoint.'));
          },
        });
    } else {
      this.endpointsApi
        .create({
          name,
          targetUrl,
          eventTypes: parsedEventTypes,
        })
        .pipe(
          finalize(() => this.savingForm.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (created) => {
            this.closeFormModal();
            this.loadEndpoints();
            this.openSecretRevealModal(created, 'created');
          },
          error: (err: unknown) => {
            this.formError.set(extractProblemMessage(err, 'Failed to create endpoint.'));
          },
        });
    }
  }

  toggleEnabled(endpoint: WebhookEndpoint): void {
    if (this.busyEndpointId()) {
      return;
    }
    this.busyEndpointId.set(endpoint.id);
    this.listError.set(null);

    this.endpointsApi
      .update(endpoint.id, { enabled: !endpoint.enabled })
      .pipe(
        finalize(() => this.busyEndpointId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => this.loadEndpoints(),
        error: (err: unknown) => {
          this.listError.set(extractProblemMessage(err, 'Could not toggle endpoint state.'));
        },
      });
  }

  rotateSecret(endpoint: WebhookEndpoint): void {
    if (this.busyEndpointId()) {
      return;
    }
    this.busyEndpointId.set(endpoint.id);
    this.listError.set(null);

    this.endpointsApi
      .rotateSecret(endpoint.id)
      .pipe(
        finalize(() => this.busyEndpointId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (rotated) => {
          this.loadEndpoints();
          this.openSecretRevealModal(rotated, 'rotated');
        },
        error: (err: unknown) => {
          this.listError.set(extractProblemMessage(err, 'Could not rotate signing secret.'));
        },
      });
  }

  openDeleteModal(endpoint: WebhookEndpoint): void {
    this.pendingDeleteEndpoint.set(endpoint);
    this.deleteError.set(null);
    this.deleteDialog()?.nativeElement.showModal();
  }

  closeDeleteModal(): void {
    const dialog = this.deleteDialog()?.nativeElement;
    if (dialog?.open) {
      dialog.close();
      dialog.returnValue = '';
    }
  }

  onDeleteDialogClose(): void {
    const dialog = this.deleteDialog()?.nativeElement;
    if (dialog) {
      dialog.returnValue = '';
    }
  }

  confirmSoftDelete(): void {
    const target = this.pendingDeleteEndpoint();
    if (!target || this.deleting()) {
      return;
    }
    this.deleting.set(true);
    this.deleteError.set(null);

    this.endpointsApi
      .softDelete(target.id)
      .pipe(
        finalize(() => this.deleting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.closeDeleteModal();
          this.pendingDeleteEndpoint.set(null);
          this.loadEndpoints();
        },
        error: (err: unknown) => {
          this.deleteError.set(extractProblemMessage(err, 'Failed to delete endpoint.'));
        },
      });
  }

  openSecretRevealModal(endpoint: WebhookEndpointWithSecret, action: 'created' | 'rotated'): void {
    this.revealedSecret.set({
      endpointName: endpoint.name,
      secret: endpoint.signingSecret,
      action,
    });
    this.secretCopied.set(false);
    this.secretDialog()?.nativeElement.showModal();
  }

  closeSecretModal(): void {
    const dialog = this.secretDialog()?.nativeElement;
    if (dialog?.open) {
      dialog.close();
      dialog.returnValue = '';
    }
    this.revealedSecret.set(null);
    this.secretCopied.set(false);
  }

  onSecretDialogClose(): void {
    const dialog = this.secretDialog()?.nativeElement;
    if (dialog) {
      dialog.returnValue = '';
    }
    this.revealedSecret.set(null);
    this.secretCopied.set(false);
  }

  async copyRevealedSecret(): Promise<void> {
    const secret = this.revealedSecret()?.secret;
    if (!secret) {
      return;
    }
    try {
      await navigator.clipboard.writeText(secret);
      this.secretCopied.set(true);
    } catch {
      this.secretCopied.set(false);
    }
  }

  private parseEventTypes(raw: string): string[] {
    const items = raw
      .split(',')
      .map((s) => s.trim())
      .filter((s) => s.length > 0);
    return items.length > 0 ? Array.from(new Set(items)) : ['*'];
  }
}
