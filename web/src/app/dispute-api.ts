import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_BASE_URL } from './config';
import { AuthApi } from './auth/auth-api';
import { DisputedReport, ReportResponse } from './models';

@Injectable({ providedIn: 'root' })
export class DisputeApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi);

  // ---------- Citoyen ----------
  dispute(reportId: number, reason: string): Observable<void> {
    return this.http.post<void>(
      `${API_BASE_URL}/reports/${reportId}/disputes`,
      { reason },
      { headers: this.headers() },
    );
  }

  getMyDisputedReportIds(): Observable<number[]> {
    return this.http.get<number[]>(`${API_BASE_URL}/reports/disputes/mine`, {
      headers: this.headers(),
    });
  }

  // ---------- Sector manager ----------
  getPendingDisputes(): Observable<DisputedReport[]> {
    return this.http.get<DisputedReport[]>(`${API_BASE_URL}/manager/disputes`, {
      headers: this.headers(),
    });
  }

  reopen(reportId: number): Observable<ReportResponse> {
    return this.http.post<ReportResponse>(
      `${API_BASE_URL}/manager/disputes/${reportId}/reopen`,
      null,
      { headers: this.headers() },
    );
  }

  reject(reportId: number): Observable<void> {
    return this.http.post<void>(`${API_BASE_URL}/manager/disputes/${reportId}/reject`, null, {
      headers: this.headers(),
    });
  }

  private headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.auth.token() ?? ''}` });
  }
}
