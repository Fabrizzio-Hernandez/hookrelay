import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';

describe('authInterceptor', () => {
  let http: HttpClient;
  let httpTesting: HttpTestingController;
  let authService: AuthService;
  let router: Router;

  beforeEach(() => {
    sessionStorage.clear();

    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });

    http = TestBed.inject(HttpClient);
    httpTesting = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpTesting.verify();
    sessionStorage.clear();
  });

  it('attaches Bearer token on protected /api/v1/** requests', () => {
    authService.login({ username: 'admin', password: 'hookrelay' }).subscribe();
    httpTesting.expectOne('/api/v1/auth/login').flush({
      accessToken: 'jwt-test-token',
      tokenType: 'Bearer',
      expiresIn: 3600,
      expiresAt: new Date(Date.now() + 3600_000).toISOString(),
    });

    http.get('/api/v1/deliveries').subscribe();
    const req = httpTesting.expectOne('/api/v1/deliveries');
    expect(req.request.headers.get('Authorization')).toBe('Bearer jwt-test-token');
    req.flush({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
  });

  it('omits Authorization header on /api/v1/auth/login', () => {
    sessionStorage.setItem('hookrelay_jwt', 'stale-token');

    http.post('/api/v1/auth/login', { username: 'admin', password: 'hookrelay' }).subscribe();
    const req = httpTesting.expectOne('/api/v1/auth/login');
    expect(req.request.headers.has('Authorization')).toBeFalse();
    req.flush({
      accessToken: 'fresh-token',
      tokenType: 'Bearer',
      expiresIn: 3600,
      expiresAt: new Date(Date.now() + 3600_000).toISOString(),
    });
  });

  it('logs out and redirects to /login on 401 from protected /api/v1/** endpoint', () => {
    const navigateSpy = spyOn(router, 'navigate').and.resolveTo(true);

    authService.login({ username: 'admin', password: 'hookrelay' }).subscribe();
    httpTesting.expectOne('/api/v1/auth/login').flush({
      accessToken: 'expired-token',
      tokenType: 'Bearer',
      expiresIn: 3600,
      expiresAt: new Date(Date.now() + 3600_000).toISOString(),
    });

    let capturedStatus = 0;
    http.get('/api/v1/endpoints').subscribe({
      error: (err) => {
        capturedStatus = err.status;
      },
    });

    const req = httpTesting.expectOne('/api/v1/endpoints');
    req.flush({ title: 'Unauthorized', status: 401 }, { status: 401, statusText: 'Unauthorized' });

    expect(capturedStatus).toBe(401);
    expect(authService.isAuthenticated()).toBeFalse();
    expect(authService.token()).toBeNull();
    expect(sessionStorage.getItem('hookrelay_jwt')).toBeNull();
    expect(navigateSpy).toHaveBeenCalledWith(['/login']);
  });

  it('does not trigger logout redirect when /api/v1/auth/login returns 401', () => {
    const logoutSpy = spyOn(authService, 'logout');

    http.post('/api/v1/auth/login', { username: 'admin', password: 'wrong' }).subscribe({
      error: () => {
        // expected
      },
    });

    httpTesting
      .expectOne('/api/v1/auth/login')
      .flush({ title: 'Authentication Failed', status: 401 }, { status: 401, statusText: 'Unauthorized' });

    expect(logoutSpy).not.toHaveBeenCalled();
  });
});
