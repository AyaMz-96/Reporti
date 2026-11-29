import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_BASE_URL, CITIZEN_ID } from './config';
import { AuthApi } from './auth/auth-api'; // NEW
import { Category, CreateReportRequest, ReportResponse, Sector } from './models';

/** Turns any failed request into a message that is safe to show the user. */
export function readError(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return 'Cannot reach the server. Is the backend running?';
    }
    const message = error.error?.message;
    if (typeof message === 'string' && message.length > 0) {
      return message;
    }
    if (error.status === 500) {
      return 'Server error (500). Check the backend console for the full stack trace.';
    }
    return `Request failed (${error.status})`;
  }
  return 'Something went wrong';
}

@Injectable({ providedIn: 'root' })
export class ReportApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi); // NEW
  private readonly citizenHeaders = new HttpHeaders({ 'X-Citizen-Id': String(CITIZEN_ID) });

  // NEW : même en-tête qu'avant + le token Supabase s'il y en a un
  // (le backend en déduit l'UUID du citoyen pour lui envoyer ses notifications)
  private createHeaders(): HttpHeaders {
    const token = this.auth.token();
    return token
      ? this.citizenHeaders.set('Authorization', `Bearer ${token}`)
      : this.citizenHeaders;
  }

  getCategories(): Observable<Category[]> {
    return this.http.get<Category[]>(`${API_BASE_URL}/categories`);
  }

  getSectors(): Observable<Sector[]> {
    return this.http.get<Sector[]>(`${API_BASE_URL}/sectors`);
  }

  createReport(request: CreateReportRequest): Observable<ReportResponse> {
    // CHANGED : this.createHeaders() à la place de this.citizenHeaders
    return this.http.post<ReportResponse>(`${API_BASE_URL}/reports`, request, { headers: this.createHeaders() });
  }

  uploadMedia(reportId: number, files: File[]): Observable<string[]> {
    const body = new FormData();
    files.forEach((file) => body.append('files', file));
    return this.http.post<string[]>(`${API_BASE_URL}/reports/${reportId}/media`, body, { headers: this.citizenHeaders });
  }
}
