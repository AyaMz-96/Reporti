import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_BASE_URL } from './config';
import { AuthApi } from './auth/auth-api';
import { ReportComment } from './models';

@Injectable({ providedIn: 'root' })
export class ReportCommentsApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi);

  getForReport(reportId: number): Observable<ReportComment[]> {
    return this.http.get<ReportComment[]>(`${API_BASE_URL}/reports/${reportId}/comments`);
  }

  addToReport(reportId: number, content: string): Observable<ReportComment> {
    const headers = new HttpHeaders({
      Authorization: `Bearer ${this.auth.token() ?? ''}`,
    });
    return this.http.post<ReportComment>(
      `${API_BASE_URL}/reports/${reportId}/comments`,
      { content },
      { headers },
    );
  }
}
