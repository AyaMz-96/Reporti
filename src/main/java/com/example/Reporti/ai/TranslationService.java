import { Component, inject, input } from '@angular/core';
import { TranslatePipe } from './language';
import { ReportTranslationApi } from './report-translation-api';

/** The small "See translation" / "See original" link shown under a report's text. */
@Component({
  selector: 'app-translate-link',
  imports: [TranslatePipe],
  template: `
    @switch (api.state(reportId())) {
      @case ('loading') {
        <span class="note">{{ 'Translating…' | translate }}</span>
      }
      @case ('translated') {
        <button type="button" class="link" (click)="api.toggle(reportId())">{{ 'See original' | translate }}</button>
        <span class="note">· {{ 'Translated with AI' | translate }}</span>
      }
      @case ('same') {
        <span class="note">{{ 'Already in your language' | translate }}</span>
      }
      @case ('error') {
        <button type="button" class="link" (click)="api.toggle(reportId())">{{ 'Translation unavailable. Try again.' | translate }}</button>
        @if (api.message(reportId())) {
          <div class="note reason">{{ api.message(reportId()) }}</div>
        }
      }
      @default {
        <button type="button" class="link" (click)="api.toggle(reportId())">{{ 'See translation' | translate }}</button>
      }
    }
  `,
  styles: [`
    :host { display: block; margin-top: .35rem; font-size: .85rem; }
    .link { background: none; border: 0; padding: 0; font: inherit; font-weight: 600; color: var(--accent-red); cursor: pointer; }
    .link:hover { text-decoration: underline; }
    .note { color: var(--muted); }
    .reason { font-size: .78rem; margin-top: .15rem; overflow-wrap: anywhere; }
  `]
})
export class TranslateLink {
  protected readonly api = inject(ReportTranslationApi);
  readonly reportId = input.required<number>();
}