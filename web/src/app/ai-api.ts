import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from './config';
import { AuthApi } from './auth/auth-api';
import {
  AgentRecommendations,
  AiStatus,
  DuplicateAction,
  DuplicateItem,
  DuplicateStatus,
  ScanStatus,
} from './models';

/**
 * Calls the AI endpoints of the Spring Boot backend (/api/ai/...).
 * They are for admins and sector managers: the Supabase token is sent on every call and checked server-side.
 * The Gemini key never reaches the browser - only the backend talks to Gemini.
 */
@Injectable({ providedIn: 'root' })
export class AiApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi);
  private readonly base = `${API_BASE_URL}/ai`;

  getStatus(): Observable<AiStatus> {
    return this.http.get<AiStatus>(`${this.base}/status`, { headers: this.headers() });
  }

  /** Available agents ranked for this report, best first. */
  getAgentRecommendations(reportId: number): Observable<AgentRecommendations> {
    return this.http.get<AgentRecommendations>(
      `${this.base}/reports/${reportId}/agent-recommendations`,
      { headers: this.headers() },
    );
  }

  /** Reports flagged as duplicates: SUSPECTED (needs review), MERGED or REMOVED. */
  getDuplicates(status: DuplicateStatus): Observable<DuplicateItem[]> {
    const params = new HttpParams().set('status', status);
    return this.http.get<DuplicateItem[]>(`${this.base}/duplicates`, {
      headers: this.headers(),
      params,
    });
  }

  /** Starts the manual check of the manager's sector (runs in the background on the server). */
  startScan(): Observable<ScanStatus> {
    return this.http.post<ScanStatus>(`${this.base}/duplicates/scan`, null, { headers: this.headers() });
  }

  getScanStatus(): Observable<ScanStatus> {
    return this.http.get<ScanStatus>(`${this.base}/duplicates/scan`, { headers: this.headers() });
  }

  /** merge / remove / dismiss a suspected duplicate, or undo a merge or removal. */
  resolveDuplicate(reportId: number, action: DuplicateAction): Observable<void> {
    return this.http.post<void>(`${this.base}/duplicates/${reportId}/${action}`, null, {
      headers: this.headers(),
    });
  }

  private headers(): HttpHeaders {
    return new HttpHeaders({
      'Content-Type': 'application/json',
      Authorization: `Bearer ${this.auth.token() ?? ''}`,
    });
  }
}
