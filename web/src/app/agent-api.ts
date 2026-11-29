import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from './config';
import { AuthApi } from './auth/auth-api';
import { AssignmentRequest, ReportResponse } from './models';

@Injectable({ providedIn: 'root' })
export class AgentApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi);

  /** Sector manager flow: available agents of my sector matching a report's category. */
  getAvailableAgents(categoryId?: number | null, sectorId?: number | null): Observable<any[]> {
    let params = new HttpParams();
    if (categoryId != null) params = params.set('categoryId', String(categoryId));
    if (sectorId != null) params = params.set('sectorId', String(sectorId));
    return this.http.get<any[]>(`${API_BASE_URL}/agents/available`, { headers: this.authHeaders(), params });
  }

  /** Sector manager flow: requests still waiting for an agent's answer. */
  getSectorRequests(): Observable<AssignmentRequest[]> {
    return this.http.get<AssignmentRequest[]>(`${API_BASE_URL}/reports/sector/requests`, { headers: this.authHeaders() });
  }

  /** Agent flow: requests a sector manager sent me. */
  getMyRequests(): Observable<AssignmentRequest[]> {
    return this.http.get<AssignmentRequest[]>(`${API_BASE_URL}/agents/me/requests`, { headers: this.authHeaders() });
  }

  /** Agent flow: accept a request (the report becomes mine and goes IN PROGRESS). */
  acceptRequest(requestId: number): Observable<ReportResponse> {
    return this.http.post<ReportResponse>(`${API_BASE_URL}/agents/me/requests/${requestId}/accept`, {}, { headers: this.authHeaders() });
  }

  /** Agent flow: decline a request. */
  declineRequest(requestId: number): Observable<void> {
    return this.http.post<void>(`${API_BASE_URL}/agents/me/requests/${requestId}/decline`, {}, { headers: this.authHeaders() });
  }

  /** Sector manager flow: send an assignment request to an agent of my sector (the agent must accept). */
  assignReport(reportId: number, agentId: string): Observable<any> {
    return this.http.patch<any>(`${API_BASE_URL}/reports/${reportId}/assign`, { agentId }, { headers: this.authHeaders() });
  }

  /** Sector manager flow: all reports of my sector (the server reads my sector from my account). */
  getSectorReports(): Observable<ReportResponse[]> {
    return this.http.get<ReportResponse[]>(`${API_BASE_URL}/reports/sector`, { headers: this.authHeaders() });
  }

  /** Agent flow: reports I'm fit for and can claim right now. */
  getMyAvailable(): Observable<ReportResponse[]> {
    return this.http.get<ReportResponse[]>(`${API_BASE_URL}/agents/me/available`, { headers: this.authHeaders() });
  }

  /** Agent flow: reports already assigned to me. */
  getMyActive(): Observable<ReportResponse[]> {
    return this.http.get<ReportResponse[]>(`${API_BASE_URL}/agents/me/active`, { headers: this.authHeaders() });
  }

  /** Agent flow: claim a report for myself. */
  claimReport(reportId: number): Observable<ReportResponse> {
    return this.http.post<ReportResponse>(`${API_BASE_URL}/agents/me/claim/${reportId}`, {}, { headers: this.authHeaders() });
  }

  private authHeaders(): HttpHeaders {
    return new HttpHeaders({
      'Content-Type': 'application/json',
      Authorization: `Bearer ${this.auth.token() ?? ''}`,
    });
  }
}
