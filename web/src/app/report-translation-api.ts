import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { API_BASE_URL } from './config';
import { LanguageService } from './language';
import { ReportTranslation } from './models';
import { readError } from './report-api';

export type TranslationState = 'idle' | 'loading' | 'translated' | 'original' | 'same' | 'error';

interface Entry {
  state: TranslationState;
  data?: ReportTranslation;
  message?: string;
}

/**
 * "See translation" / "See original" for report posts (like X or Facebook).
 *
 * The text is translated by the backend with Gemini into the language of the interface and cached there,
 * so opening the same translation again costs nothing. This service only remembers, per report and
 * interface language, whether the reader is looking at the translation or at the original.
 */
@Injectable({ providedIn: 'root' })
export class ReportTranslationApi {
  private readonly http = inject(HttpClient);
  private readonly language = inject(LanguageService);
  private readonly entries = signal<Record<string, Entry>>({});

  /** Title to display: the translation while it is switched on, otherwise the original. */
  titleOf(report: { id: number; title: string }): string {
    const entry = this.entry(report.id);
    return entry.state === 'translated' && entry.data?.title ? entry.data.title : report.title;
  }

  descriptionOf(report: { id: number; description: string }): string {
    const entry = this.entry(report.id);
    return entry.state === 'translated' && entry.data?.description ? entry.data.description : report.description;
  }

  state(reportId: number): TranslationState {
    return this.entry(reportId).state;
  }

  message(reportId: number): string {
    return this.entry(reportId).message ?? '';
  }

  /** First press translates, then it flips between the translation and the original. */
  toggle(reportId: number): void {
    const entry = this.entry(reportId);
    switch (entry.state) {
      case 'translated':
        this.set(reportId, { ...entry, state: 'original' });
        break;
      case 'original':
        this.set(reportId, { ...entry, state: 'translated' });
        break;
      case 'idle':
      case 'error':
        this.fetch(reportId);
        break;
      default:
        break; // loading, or already in the reader's language
    }
  }

  private fetch(reportId: number): void {
    this.set(reportId, { state: 'loading' });
    const params = new HttpParams().set('lang', this.code());
    this.http.get<ReportTranslation>(`${API_BASE_URL}/reports/${reportId}/translation`, { params }).subscribe({
      next: (data) => this.set(reportId, { state: data.sameLanguage ? 'same' : 'translated', data }),
      error: (e) => this.set(reportId, { state: 'error', message: readError(e) }),
    });
  }

  private code(): string {
    return this.language.language().toLowerCase();
  }

  private key(reportId: number): string {
    return `${reportId}:${this.code()}`;   // changing the interface language starts again from the original
  }

  private entry(reportId: number): Entry {
    return this.entries()[this.key(reportId)] ?? { state: 'idle' };
  }

  private set(reportId: number, entry: Entry): void {
    this.entries.update((all) => ({ ...all, [this.key(reportId)]: entry }));
  }
}
