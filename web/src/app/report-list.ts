import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, effect, inject, signal, untracked } from '@angular/core'; // NEW: untracked
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { AuthApi } from './auth/auth-api';
import { DisputeApi } from './dispute-api';

import { Category, PriorityLevel, ReportComment, ReportResponse, ReportStatus } from './models';
import { readError } from './report-api';
import { ReportCommentsApi } from './report-comments-api';
import { ReportListApi } from './report-list-api';
import { LoadingSpinner } from './loading-spinner/loading-spinner';
import { LanguageService, TranslatePipe } from './language';

const PAGE_SIZE = 5;

@Component({
  selector: 'app-report-list',
  imports: [DatePipe, LoadingSpinner, RouterLink, TranslatePipe],
  templateUrl: './report-list.html',
  styleUrl: './report-list.css',
})
export class ReportList implements OnInit {
  private readonly api = inject(ReportListApi);
  private readonly commentsApi = inject(ReportCommentsApi);
  private readonly disputeApi = inject(DisputeApi); // NEW
  private readonly requestedCommentIds = new Set<number>();
  private readonly loadedCommentIds = new Set<number>();
  readonly auth = inject(AuthApi);
  readonly language = inject(LanguageService);

  readonly statuses: ReportStatus[] = ['RECEIVED', 'IN_PROGRESS', 'RESOLVED', 'REJECTED'];
  readonly priorities: PriorityLevel[] = ['URGENT', 'NORMAL', 'LOW'];

  // The app is zoneless, so everything that changes after an async call must be a signal
  readonly reports = signal<ReportResponse[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly loading = signal(true);
  readonly errorMessage = signal<string | null>(null);

  readonly search = signal('');
  readonly categoryId = signal<number | null>(null);
  readonly status = signal<ReportStatus | null>(null);
  readonly priority = signal<PriorityLevel | null>(null);
  readonly page = signal(0);
  readonly filterOpen = signal(false);
  readonly commentsByReport = signal<Record<number, ReportComment[]>>({});
  readonly commentsLoading = signal<Record<number, boolean>>({});
  readonly commentsErrors = signal<Record<number, string>>({});
  readonly commentDrafts = signal<Record<number, string>>({});
  readonly commentSubmitting = signal<Record<number, boolean>>({});

  // --- Contestation d'une résolution ---
  readonly disputedIds = signal<ReadonlySet<number>>(new Set());
  readonly disputeTarget = signal<ReportResponse | null>(null);
  readonly disputeReason = signal('');
  readonly disputeSubmitting = signal(false);
  readonly disputeError = signal<string | null>(null);
  // ---------------------------------------------------------

  constructor() {
    effect(() => {
      for (const report of this.pageItems()) {
        this.loadComments(report.id);
      }
    });

    // NEW : seul un citoyen connecté peut contester -> on charge les reports qu'il a déjà contestés
    effect(() => {
      const user = this.auth.user();
      if (user?.role === 'citizen') {
        untracked(() =>
          this.disputeApi.getMyDisputedReportIds().subscribe({
            next: (ids) => this.disputedIds.set(new Set(ids)),
            error: () => this.disputedIds.set(new Set()),
          }),
        );
      } else {
        this.disputedIds.set(new Set());
      }
    });
  }

  readonly filtered = computed(() => {
    const term = this.search().trim().toLowerCase();
    const categoryId = this.categoryId();
    const status = this.status();
    const priority = this.priority();

    return this.reports().filter(
      (report) =>
        (!term ||
          report.title.toLowerCase().includes(term) ||
          report.description.toLowerCase().includes(term)) &&
        (categoryId === null || report.categoryId === categoryId) &&
        (status === null || report.status === status) &&
        (priority === null || report.priority === priority),
    );
  });

  readonly pageCount = computed(() => Math.max(1, Math.ceil(this.filtered().length / PAGE_SIZE)));

  readonly pageItems = computed(() => {
    const start = this.page() * PAGE_SIZE;
    return this.filtered().slice(start, start + PAGE_SIZE);
  });

  ngOnInit(): void {
    forkJoin({
      reports: this.api.getReports(),
      categories: this.api.getCategories(),
    }).subscribe({
      next: ({ reports, categories }) => {
        this.reports.set(reports);
        this.categories.set(categories);
        this.loading.set(false);
      },
      error: (error) => {
        this.errorMessage.set(`Could not load reports: ${readError(error)}`);
        this.loading.set(false);
      },
    });
  }

  categoryName(id: number): string {
    return this.categories().find((category) => category.id === id)?.name ?? `#${id}`;
  }

  isVideo(url: string): boolean {
    return /\.(?:mp4|webm|mov|m4v|ogv|ogg|3gp)(?:$|[?#])/i.test(url);
  }

  // ---------- NEW : méthodes de contestation ----------

  /** Bouton visible seulement pour un report RESOLVED et un citoyen connecté. */
  canDispute(report: ReportResponse): boolean {
    return report.status === 'RESOLVED' && this.auth.user()?.role === 'citizen';
  }

  hasDisputed(reportId: number): boolean {
    return this.disputedIds().has(reportId);
  }

  openDispute(report: ReportResponse): void {
    if (!this.canDispute(report) || this.hasDisputed(report.id)) {
      return;
    }
    this.disputeReason.set('');
    this.disputeError.set(null);
    this.disputeTarget.set(report);
  }

  closeDispute(): void {
    if (!this.disputeSubmitting()) {
      this.disputeTarget.set(null);
    }
  }

  updateDisputeReason(event: Event): void {
    this.disputeReason.set((event.target as HTMLTextAreaElement).value);
  }

  submitDispute(): void {
    const report = this.disputeTarget();
    const reason = this.disputeReason().trim();
    if (!report || !reason || this.disputeSubmitting() || !this.canDispute(report)) {
      return;
    }
    this.disputeSubmitting.set(true);
    this.disputeError.set(null);
    this.disputeApi.dispute(report.id, reason).subscribe({
      next: () => {
        this.disputedIds.update((ids) => new Set(ids).add(report.id));
        this.disputeSubmitting.set(false);
        this.disputeTarget.set(null);
      },
      error: (error) => {
        // 409 = ce citoyen a déjà contesté ce report
        if (error?.status === 409) {
          this.disputedIds.update((ids) => new Set(ids).add(report.id));
          this.disputeTarget.set(null);
        } else {
          this.disputeError.set(readError(error));
        }
        this.disputeSubmitting.set(false);
      },
    });
  }

  // ----------------------------------------------------

  commentsFor(reportId: number): ReportComment[] {
    return this.commentsByReport()[reportId] ?? [];
  }

  commentDraft(reportId: number): string {
    return this.commentDrafts()[reportId] ?? '';
  }

  updateCommentDraft(reportId: number, event: Event): void {
    const content = (event.target as HTMLTextAreaElement).value;
    this.commentDrafts.update((drafts) => ({ ...drafts, [reportId]: content }));
  }

  retryComments(reportId: number): void {
    this.commentsErrors.update((errors) => {
      const next = { ...errors };
      delete next[reportId];
      return next;
    });
    this.loadComments(reportId);
  }

  submitComment(reportId: number): void {
    const content = this.commentDraft(reportId).trim();
    if (!content || this.commentSubmitting()[reportId] || !this.auth.isLoggedIn()) {
      return;
    }

    this.commentSubmitting.update((state) => ({ ...state, [reportId]: true }));
    this.commentsErrors.update((errors) => {
      const next = { ...errors };
      delete next[reportId];
      return next;
    });
    this.commentsApi.addToReport(reportId, content).subscribe({
      next: (comment) => {
        this.commentsByReport.update((comments) => ({
          ...comments,
          [reportId]: [...(comments[reportId] ?? []), comment],
        }));
        this.commentDrafts.update((drafts) => ({ ...drafts, [reportId]: '' }));
        this.commentSubmitting.update((state) => ({ ...state, [reportId]: false }));
      },
      error: (error) => {
        this.commentsErrors.update((errors) => ({
          ...errors,
          [reportId]: readError(error),
        }));
        this.commentSubmitting.update((state) => ({ ...state, [reportId]: false }));
      },
    });
  }

  private loadComments(reportId: number): void {
    if (this.requestedCommentIds.has(reportId) || this.loadedCommentIds.has(reportId)) {
      return;
    }
    this.requestedCommentIds.add(reportId);
    this.commentsLoading.update((state) => ({ ...state, [reportId]: true }));
    this.commentsApi.getForReport(reportId).subscribe({
      next: (comments) => {
        this.loadedCommentIds.add(reportId);
        this.requestedCommentIds.delete(reportId);
        this.commentsByReport.update((current) => ({ ...current, [reportId]: comments }));
        this.commentsLoading.update((state) => ({ ...state, [reportId]: false }));
      },
      error: (error) => {
        this.requestedCommentIds.delete(reportId);
        this.commentsErrors.update((errors) => ({
          ...errors,
          [reportId]: readError(error),
        }));
        this.commentsLoading.update((state) => ({ ...state, [reportId]: false }));
      },
    });
  }

  onSearch(event: Event): void {
    this.search.set((event.target as HTMLInputElement).value);
    this.page.set(0);
  }

  onCategory(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    this.categoryId.set(value === '' ? null : Number(value));
    this.page.set(0);
  }

  onStatus(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    this.status.set(value === '' ? null : (value as ReportStatus));
    this.page.set(0);
  }

  onPriority(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    this.priority.set(value === '' ? null : (value as PriorityLevel));
    this.page.set(0);
  }

  reset(): void {
    this.search.set('');
    this.categoryId.set(null);
    this.status.set(null);
    this.priority.set(null);
    this.page.set(0);
  }

  toggleFilters(): void {
    this.filterOpen.update((open) => !open);
  }

  closeFilters(): void {
    this.filterOpen.set(false);
  }

  previous(): void {
    this.page.update((page) => Math.max(0, page - 1));
  }

  next(): void {
    this.page.update((page) => Math.min(this.pageCount() - 1, page + 1));
  }
}
