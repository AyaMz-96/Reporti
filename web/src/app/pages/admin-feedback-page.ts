import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';

import { FeedbackApi, FeedbackMessage } from '../feedback-api';
import { LanguageService, TranslatePipe } from '../language';
import { readError } from '../report-api';

@Component({
  selector: 'app-admin-feedback-page',
  imports: [DatePipe, TranslatePipe],
  template: `
    <main class="wrap">
      <header class="top">
        <div>
          <h1>{{ 'Contact feedback' | translate }}</h1>
          <p class="muted">{{ 'Messages submitted through the Contact page.' | translate }}</p>
        </div>
        @if (!loading() && !error()) {
          <p class="count">{{ feedback().length }} {{ 'message(s)' | translate }}</p>
        }
      </header>

      @if (error()) {
        <p class="error" role="alert">{{ error() | translate }}</p>
      }

      @if (loading()) {
        <section class="card" role="status">{{ 'Loading feedback…' | translate }}</section>
      } @else if (error()) {
        <section class="card unavailable">
          <p>{{ 'Could not load feedback.' | translate }}</p>
          <button type="button" (click)="retry()">{{ 'Retry' | translate }}</button>
        </section>
      } @else if (feedback().length === 0) {
        <section class="card empty">{{ 'No feedback has been submitted yet.' | translate }}</section>
      } @else {
        <section class="feedback-list" [attr.aria-label]="'Contact feedback' | translate">
          @for (item of feedback(); track item.id) {
            <article class="card">
              <header class="message-header">
                <div>
                  <h2>{{ item.name || ('Anonymous' | translate) }}</h2>
                  @if (item.email) {
                    <a [href]="'mailto:' + item.email">{{ item.email }}</a>
                  } @else {
                    <span class="muted">{{ 'No reply email provided' | translate }}</span>
                  }
                </div>
                <time [dateTime]="item.createdAt">{{ item.createdAt | date: 'medium':undefined:language.locale }}</time>
              </header>
              <p class="message">{{ item.message }}</p>
            </article>
          }
        </section>
      }
    </main>
  `,
  styles: [`
    :host { display: block; color: var(--text-main); }
    .wrap { max-width: 1000px; margin: 2rem auto 4rem; padding: 0 1rem; display: grid; gap: 1rem; }
    .top, .message-header { display: flex; justify-content: space-between; align-items: flex-start; gap: 1rem; flex-wrap: wrap; }
    h1, h2 { margin: 0; color: var(--text-main); }
    h2 { font-size: 1.15rem; }
    .muted, time, .count { color: var(--muted); }
    .muted { margin: .35rem 0 0; }
    .count { margin: 0; }
    .feedback-list { display: grid; gap: 1rem; }
    .card { padding: 1.35rem 1.5rem; border: 1px solid var(--border); border-radius: 18px; background: var(--surface-solid); box-shadow: 0 8px 24px rgba(0,0,0,.06); }
    .unavailable { display: flex; align-items: center; justify-content: space-between; gap: 1rem; }
    .unavailable p { margin: 0; color: var(--muted); }
    button { padding: .5rem 1rem; border: 1px solid var(--border); border-radius: 999px; background: var(--surface-solid); color: var(--text-main); font: inherit; font-weight: 700; cursor: pointer; }
    .message-header a { display: inline-block; margin-top: .35rem; color: var(--accent-red); }
    .message { margin: 1rem 0 0; line-height: 1.7; white-space: pre-wrap; overflow-wrap: anywhere; }
    .empty { color: var(--muted); }
    .error { margin: 0; color: var(--accent-red); }
    @media (max-width: 600px) {
      .card { padding: 1rem; }
      .message-header { display: grid; }
    }
  `],
})
export class AdminFeedbackPage implements OnInit {
  private readonly feedbackApi = inject(FeedbackApi);
  protected readonly language = inject(LanguageService);
  protected readonly feedback = signal<FeedbackMessage[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.load();
  }

  protected retry(): void {
    this.load();
  }

  private load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.feedbackApi.listForAdmin().subscribe({
      next: (messages) => {
        this.feedback.set(messages);
        this.loading.set(false);
      },
      error: (error) => {
        this.error.set(readError(error));
        this.loading.set(false);
      },
    });
  }
}
