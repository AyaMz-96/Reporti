import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { AuthApi } from './auth/auth-api';
import { API_BASE_URL } from './config';

export interface SubmitFeedback {
  name: string | null;
  email: string | null;
  message: string;
}

export interface FeedbackMessage {
  id: number;
  name: string;
  email: string | null;
  message: string;
  createdAt: string;
}

@Injectable({ providedIn: 'root' })
export class FeedbackApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi);

  submit(feedback: SubmitFeedback): Observable<FeedbackMessage> {
    return this.http.post<FeedbackMessage>(`${API_BASE_URL}/feedback`, feedback);
  }

  listForAdmin(): Observable<FeedbackMessage[]> {
    const headers = new HttpHeaders({
      Authorization: `Bearer ${this.auth.token() ?? ''}`,
    });
    return this.http.get<FeedbackMessage[]>(`${API_BASE_URL}/admin/feedback`, { headers });
  }
}
