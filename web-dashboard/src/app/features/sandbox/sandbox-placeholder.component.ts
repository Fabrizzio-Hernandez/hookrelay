import { ChangeDetectionStrategy, Component } from '@angular/core';

@Component({
  selector: 'app-sandbox-placeholder',
  template: `
    <section
      class="rounded-xl border border-[var(--surface-border)] bg-[var(--surface-panel)] p-6 shadow-xs"
    >
      <p class="font-mono text-xs font-semibold tracking-wider text-sky-600 uppercase dark:text-sky-400">
        Slice 3C
      </p>
      <h1 class="mt-1 text-2xl font-bold tracking-tight">Interactive Sandbox</h1>
      <p class="mt-2 max-w-2xl text-sm text-slate-600 dark:text-slate-400">
        The built-in webhook sandbox UI (failure mode toggles, 1-click bootstrap, event trigger, and live HMAC signature inspector) will be implemented in Slice 3C.
      </p>
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SandboxPlaceholderComponent {}
