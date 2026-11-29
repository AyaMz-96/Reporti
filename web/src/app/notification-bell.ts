import { DatePipe } from '@angular/common';
import { Component, DestroyRef, OnInit, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { Observable } from 'rxjs';

import { AgentWorkApi } from './agent-work-api';
import { AuthApi } from './auth/auth-api';

import { AppNotification, NotificationType } from './models';
import { NotificationApi } from './notification-api';
import { readError } from './report-api';
import { LoadingSpinner } from './loading-spinner/loading-spinner';
import { LanguageService, TranslatePipe } from './language';

// How often the list is refreshed, so new notifications show up without reloading the page
const REFRESH_INTERVAL_MS = 30000;

const TYPE_LABELS: Record<NotificationType, string> = {
  STATUS_CHANGED: 'Status update',
  NEW_COMMENT: 'New comment',
  ASSIGNED: 'New assignment',
  URGENT_UPDATE: 'Urgent',
  NEW_REPORT: 'New report',
  DISPUTE: 'Dispute',
  AGENT_REFUSAL: 'Agent refusal',
  SYSTEM_ALERT: 'System alert',
};

@Component({
  selector: 'app-notification-bell',
  imports: [DatePipe, LoadingSpinner, TranslatePipe],
  templateUrl: './notification-bell.html',
  styleUrl: './notification-bell.css',
})
export class NotificationBell implements OnInit {
  private readonly citizenApi = inject(NotificationApi);
  private readonly staffApi = inject(AgentWorkApi);
  private readonly auth = inject(AuthApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  readonly language = inject(LanguageService);

  // The app is zoneless, so everything that changes after an async call must be a signal
  readonly notifications = signal<AppNotification[]>([]);
  readonly open = signal(false);
  readonly loading = signal(true);
  readonly errorMessage = signal<string | null>(null);

  readonly unreadCount = computed(
    () => this.notifications().filter((notification) => !notification.isRead).length,
  );

  constructor() {
    // Reload whenever the logged-in user changes (login / logout / role)
    effect(() => {
      this.auth.user();
      untracked(() => {
        this.notifications.set([]);
        this.loading.set(true);
        this.load();
      });
    });
  }

  /** Agents and sector managers read their own notifications (Bearer token), never the citizen ones. */
  private get isStaff(): boolean {
    const role = this.auth.user()?.role;
    return role === 'agent' || role === 'sector_manager';
  }

  ngOnInit(): void {
    const timer = setInterval(() => this.load(), REFRESH_INTERVAL_MS);
    this.destroyRef.onDestroy(() => clearInterval(timer));
  }

  toggle(): void {
    this.open.update((value) => !value);
  }

  label(notification: AppNotification): string {
    // The type column does not exist in the database yet, so it can be missing
    return notification.type ? TYPE_LABELS[notification.type] : 'Notification';
  }

  /** A dispute notification takes the sector manager straight to the Manage Disputes page. */
  openNotification(notification: AppNotification): void {
    this.markAsRead(notification);
    if (notification.type === 'DISPUTE' && this.auth.user()?.role === 'sector_manager') {
      this.open.set(false);
      this.router.navigateByUrl('/manager/disputes');
    }
  }

  markAsRead(notification: AppNotification): void {
    if (notification.isRead) {
      return;
    }
    const request = this.isStaff
      ? this.staffApi.markNotificationRead(notification.id)
      : this.citizenApi.markAsRead(notification.id);
    request.subscribe({
      next: () =>
        this.notifications.update((list) =>
          list.map((item) => (item.id === notification.id ? { ...item, isRead: true } : item)),
        ),
      error: (error) => this.errorMessage.set(readError(error)),
    });
  }

  markAllAsRead(): void {
    const request = this.isStaff
      ? this.staffApi.markAllNotificationsRead()
      : this.citizenApi.markAllAsRead();
    request.subscribe({
      next: () =>
        this.notifications.update((list) => list.map((item) => ({ ...item, isRead: true }))),
      error: (error) => this.errorMessage.set(readError(error)),
    });
  }

  private load(): void {
    const role = this.auth.user()?.role;
    if (role !== 'citizen' && !this.isStaff) {
      // Anonymous visitors and admins have no notifications
      this.notifications.set([]);
      this.loading.set(false);
      return;
    }
    const request: Observable<AppNotification[]> = this.isStaff
      ? this.staffApi.getNotifications()
      : this.citizenApi.getNotifications();
    request.subscribe({
      next: (list) => {
        this.notifications.set(list);
        this.errorMessage.set(null);
        this.loading.set(false);
      },
      error: (error) => {
        this.errorMessage.set(readError(error));
        this.loading.set(false);
      },
    });
  }
}
