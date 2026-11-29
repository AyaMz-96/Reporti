import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthApi, errorMessage } from '../auth/auth-api';
import { TranslatePipe } from '../language';

@Component({
  selector: 'app-login-page',
  imports: [ReactiveFormsModule, RouterLink, TranslatePipe],
  styleUrl: './auth-pages.css',
  template: `
    <main class="auth-page">
      <section class="auth-card">
        <h1>{{ 'Welcome back' | translate }}</h1>
        <p class="sub">{{ 'Log in to follow your reports.' | translate }}</p>

        @if (error()) { <p class="alert error">{{ error() | translate }}</p> }

        <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
          <label>
            {{ 'Email' | translate }}
            <input type="email" formControlName="email" autocomplete="email" />
            @if (form.controls.email.touched && form.controls.email.invalid) {
              <span class="field-error">{{ 'Enter a valid email.' | translate }}</span>
            }
          </label>
          <label>
            {{ 'Password' | translate }}
            <input type="password" formControlName="password" autocomplete="current-password" />
            @if (form.controls.password.touched && form.controls.password.invalid) {
              <span class="field-error">{{ 'Password is required.' | translate }}</span>
            }
          </label>
          <button class="auth-btn" type="submit" [disabled]="loading()">
            {{ (loading() ? 'Logging in…' : 'Log in') | translate }}
          </button>
        </form>

        <div class="auth-links">
          <a routerLink="/forgot-password">{{ 'Forgot password?' | translate }}</a>
          <a routerLink="/register">{{ 'Create an account' | translate }}</a>
        </div>
      </section>
    </main>
  `,
})
export class LoginPage {
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly auth = inject(AuthApi);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly loading = signal(false);
  protected readonly error = signal('');

  protected readonly form = this.fb.group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });

  /** Where to go after login: the page the visitor was redirected from, else /account. */
  private returnUrl(): string {
    const url = this.route.snapshot.queryParamMap.get('returnUrl');
    // Only same-site relative paths, to avoid open redirects
    return url && url.startsWith('/') && !url.startsWith('//') ? url : '/account';
  }

  protected submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set('');
    this.auth.login(this.form.getRawValue()).subscribe({
      next: () => this.router.navigateByUrl(this.returnUrl()),
      error: (e) => {
        this.error.set(errorMessage(e));
        this.loading.set(false);
      },
    });
  }
}
