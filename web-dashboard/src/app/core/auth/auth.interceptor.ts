import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const authService = inject(AuthService);

  const isProtectedApi =
    req.url.includes('/api/v1/') && !req.url.includes('/api/v1/auth/login');

  const token = authService.token();
  const outboundReq =
    isProtectedApi && token
      ? req.clone({
          headers: req.headers.set('Authorization', `Bearer ${token}`),
        })
      : req;

  return next(outboundReq).pipe(
    catchError((error: unknown) => {
      if (isProtectedApi && error instanceof HttpErrorResponse && error.status === 401) {
        authService.logout(true);
      }
      return throwError(() => error);
    }),
  );
};
