import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, tap } from 'rxjs';
import { LoginRequest, LoginResponse } from '../models/auth.models';

const STORAGE_TOKEN_KEY = 'hookrelay_jwt';
const STORAGE_USER_KEY = 'hookrelay_user';
const STORAGE_EXPIRES_KEY = 'hookrelay_jwt_expires_at';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly _token = signal<string | null>(this.readStoredToken());
  private readonly _username = signal<string | null>(this.readStorage(STORAGE_USER_KEY));

  readonly token = this._token.asReadonly();
  readonly username = this._username.asReadonly();
  readonly isAuthenticated = computed(() => this._token() !== null);

  login(credentials: LoginRequest): Observable<LoginResponse> {
    return this.http.post<LoginResponse>('/api/v1/auth/login', credentials).pipe(
      tap((response) => {
        this._token.set(response.accessToken);
        this._username.set(credentials.username);
        this.writeStorage(STORAGE_TOKEN_KEY, response.accessToken);
        this.writeStorage(STORAGE_USER_KEY, credentials.username);
        this.writeStorage(STORAGE_EXPIRES_KEY, response.expiresAt);
      }),
    );
  }

  logout(redirectToLogin = true): void {
    this._token.set(null);
    this._username.set(null);
    this.removeStorage(STORAGE_TOKEN_KEY);
    this.removeStorage(STORAGE_USER_KEY);
    this.removeStorage(STORAGE_EXPIRES_KEY);
    if (redirectToLogin) {
      void this.router.navigate(['/login']);
    }
  }

  private readStoredToken(): string | null {
    const token = this.readStorage(STORAGE_TOKEN_KEY);
    if (!token) {
      return null;
    }
    const expiresAt = this.readStorage(STORAGE_EXPIRES_KEY);
    if (expiresAt) {
      const expiryMs = Date.parse(expiresAt);
      if (!Number.isNaN(expiryMs) && expiryMs <= Date.now()) {
        this.removeStorage(STORAGE_TOKEN_KEY);
        this.removeStorage(STORAGE_USER_KEY);
        this.removeStorage(STORAGE_EXPIRES_KEY);
        return null;
      }
    }
    return token;
  }

  private readStorage(key: string): string | null {
    try {
      return sessionStorage.getItem(key);
    } catch {
      return null;
    }
  }

  private writeStorage(key: string, value: string): void {
    try {
      sessionStorage.setItem(key, value);
    } catch {
      // Ignore storage quota / privacy mode errors
    }
  }

  private removeStorage(key: string): void {
    try {
      sessionStorage.removeItem(key);
    } catch {
      // Ignore storage errors
    }
  }
}
