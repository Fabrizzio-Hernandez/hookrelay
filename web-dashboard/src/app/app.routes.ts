import { Routes } from '@angular/router';
import { authGuard, guestGuard } from './core/auth/auth.guard';
import { AppShellComponent } from './layout/app-shell.component';

export const routes: Routes = [
  {
    path: 'login',
    canActivate: [guestGuard],
    loadComponent: () =>
      import('./features/login/login.component').then((m) => m.LoginComponent),
  },
  {
    path: '',
    component: AppShellComponent,
    canActivate: [authGuard],
    children: [
      {
        path: 'deliveries',
        loadComponent: () =>
          import('./features/deliveries/deliveries.component').then(
            (m) => m.DeliveriesComponent,
          ),
      },
      {
        path: 'endpoints',
        loadComponent: () =>
          import('./features/endpoints/endpoints.component').then(
            (m) => m.EndpointsComponent,
          ),
      },
      {
        path: 'sandbox',
        loadComponent: () =>
          import('./features/sandbox/sandbox-placeholder.component').then(
            (m) => m.SandboxPlaceholderComponent,
          ),
      },
      {
        path: '',
        pathMatch: 'full',
        redirectTo: 'deliveries',
      },
    ],
  },
  {
    path: '**',
    redirectTo: 'deliveries',
  },
];
