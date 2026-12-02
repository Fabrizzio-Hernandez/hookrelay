import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { AuthService } from './auth.service';

describe('AuthService', () => {
  let service: AuthService;
  let httpTesting: HttpTestingController;
  let router: Router;

  beforeEach(() => {
    sessionStorage.clear();

    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });

    service = TestBed.inject(AuthService);
    httpTesting = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpTesting.verify();
    sessionStorage.clear();
  });

  it('stores JWT in sessionStorage and updates auth signals on login', () => {
    expect(service.isAuthenticated()).toBeFalse();

    const futureExpiry = new Date(Date.now() + 3600_000).toISOString();
    service.login({ username: 'admin', password: 'hookrelay' }).subscribe();

    const req = httpTesting.expectOne('/api/v1/auth/login');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ username: 'admin', password: 'hookrelay' });
    req.flush({
      accessToken: 'jwt-abc-123',
      tokenType: 'Bearer',
      expiresIn: 3600,
      expiresAt: futureExpiry,
    });

    expect(service.isAuthenticated()).toBeTrue();
    expect(service.token()).toBe('jwt-abc-123');
    expect(service.username()).toBe('admin');
    expect(sessionStorage.getItem('hookrelay_jwt')).toBe('jwt-abc-123');
  });

  it('clears sessionStorage and navigates to /login on logout', () => {
    const navigateSpy = spyOn(router, 'navigate').and.resolveTo(true);

    service.login({ username: 'admin', password: 'hookrelay' }).subscribe();
    httpTesting.expectOne('/api/v1/auth/login').flush({
      accessToken: 'jwt-abc-123',
      tokenType: 'Bearer',
      expiresIn: 3600,
      expiresAt: new Date(Date.now() + 3600_000).toISOString(),
    });

    service.logout(true);

    expect(service.isAuthenticated()).toBeFalse();
    expect(service.token()).toBeNull();
    expect(sessionStorage.getItem('hookrelay_jwt')).toBeNull();
    expect(navigateSpy).toHaveBeenCalledWith(['/login']);
  });
});
