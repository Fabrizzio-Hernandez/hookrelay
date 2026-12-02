import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { extractProblemMessage } from '../../core/models/api.models';

/** Matches default operator credentials in event-api/src/main/resources/application.yml */
const DEMO_USERNAME = 'admin';
const DEMO_PASSWORD = 'hookrelay';

@Component({
  selector: 'app-login',
  imports: [FormsModule],
  templateUrl: './login.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly username = signal('');
  readonly password = signal('');
  readonly showPassword = signal(false);
  readonly submitting = signal(false);
  readonly submitted = signal(false);
  readonly errorMessage = signal<string | null>(null);

  fillDemoCredentials(): void {
    this.username.set(DEMO_USERNAME);
    this.password.set(DEMO_PASSWORD);
    this.errorMessage.set(null);
  }

  togglePasswordVisibility(): void {
    this.showPassword.update((v) => !v);
  }

  onSubmit(): void {
    this.submitted.set(true);
    const user = this.username().trim();
    const pass = this.password();
    if (!user || !pass || this.submitting()) {
      return;
    }

    this.submitting.set(true);
    this.errorMessage.set(null);

    this.auth
      .login({ username: user, password: pass })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          const returnUrl = this.route.snapshot.queryParamMap.get('returnUrl') || '/deliveries';
          void this.router.navigateByUrl(returnUrl);
        },
        error: (err: unknown) => {
          this.errorMessage.set(extractProblemMessage(err, 'Authentication failed. Check your credentials.'));
        },
      });
  }
}
