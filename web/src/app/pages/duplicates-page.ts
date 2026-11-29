import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { AiApi } from '../ai-api';
import { ReportListApi } from '../report-list-api';
import { readError } from '../report-api';
import { AiStatus, Category, DuplicateAction, DuplicateItem, DuplicateStatus, ScanStatus } from '../models';
import { LanguageService, TranslatePipe } from '../language';

type Tab = { status: DuplicateStatus; label: string };

@Component({
  selector: 'app-duplicates-page',
  imports: [DatePipe, TranslatePipe],
  template: `
    <main class="wrap">
      <header class="top">
        <div>
          <h1>{{ 'Duplicate reports' | translate }}</h1>
          <p class="muted">{{ 'Reports the AI recognised as the same problem as an existing report' | translate }}</p>
        </div>
        <button type="button" class="primary" [disabled]="scanRunning() || !canScan()" (click)="startScan()">
          {{ (scanRunning() ? 'Checking…' : 'Check for duplicates now') | translate }}
        </button>
      </header>

      @if (scan(); as s) {
        @if (s.running) {
          <p class="muted">{{ 'Checking…' | translate }} {{ s.processed }} / {{ s.total }}</p>
        } @else if (s.finishedAt) {
          <p class="muted">
            {{ 'Last check' | translate }}: {{ s.total }} {{ 'reports checked' | translate }} ·
            {{ s.merged }} {{ 'merged' | translate }} ·
            {{ s.removed }} {{ 'removed' | translate }} ·
            {{ s.flagged }} {{ 'flagged for review' | translate }} ·
            {{ s.geminiCalls }} {{ 'AI calls' | translate }}
            @if (s.failed > 0) { · {{ s.failed }} {{ 'failed' | translate }} }
          </p>
        }
      }

      @if (aiStatus(); as s) {
        @if (!s.duplicateDetectionEnabled) {
          <p class="warn">{{ 'Duplicate detection is switched off on the server.' | translate }}</p>
        } @else if (!s.geminiConfigured) {
          <p class="warn">{{ 'No Gemini API key is configured on the server: new reports are not being checked for duplicates.' | translate }}</p>
        }
      }

      @if (error()) { <p class="err">{{ error() }}</p> }
      @if (info()) { <p class="ok">{{ info() }}</p> }

      <nav class="tabs" [attr.aria-label]="'Duplicate reports' | translate">
        @for (tab of tabs; track tab.status) {
          <button type="button" class="tab" [class.active]="activeTab() === tab.status" (click)="selectTab(tab.status)">
            {{ tab.label | translate }}
          </button>
        }
      </nav>

      @if (loading()) {
        <p class="muted">{{ 'Loading…' | translate }}</p>
      } @else if (items().length === 0) {
        <section class="card"><p class="muted">{{ emptyMessage() | translate }}</p></section>
      } @else {
        @for (item of items(); track item.reportId) {
          <section class="card">
            <div class="meta">
              @if (item.confidence != null) {
                <span class="badge">{{ 'Confidence' | translate }} {{ percent(item.confidence) }}%</span>
              }
              @if (item.distanceMeters != null) {
                <span class="badge">{{ item.distanceMeters }} m</span>
              }
              <span class="badge">{{ categoryName(item.categoryId) }}</span>
            </div>

            <div class="pair">
              <div class="side">
                <div class="small">{{ 'Flagged report' | translate }} · {{ item.createdAt | date: 'short':undefined:language.locale }}</div>
                <strong>#{{ item.reportId }} · {{ item.title }}</strong>
                <p>{{ item.description }}</p>
              </div>
              <div class="side">
                <div class="small">{{ 'Same problem as' | translate }}</div>
                <strong>#{{ item.primaryReportId }} · {{ item.primaryTitle }}</strong>
                @if (item.primaryStatus) {
                  <p><span class="badge">{{ item.primaryStatus.replace('_', ' ') | translate }}</span></p>
                }
              </div>
            </div>

            @if (item.reason) {
              <p class="reason">✨ {{ item.reason }}</p>
            }

            <div class="actions">
              @if (item.status === 'SUSPECTED') {
                <button type="button" class="action-btn" (click)="act(item, 'dismiss')" [disabled]="busy()">{{ 'Not a duplicate' | translate }}</button>
                <button type="button" class="danger" (click)="ask(item, 'remove')" [disabled]="busy()">{{ 'Remove' | translate }}</button>
                <button type="button" class="primary" (click)="ask(item, 'merge')" [disabled]="busy()">{{ 'Merge' | translate }}</button>
              } @else {
                <button type="button" class="action-btn" (click)="ask(item, 'undo')" [disabled]="busy()">{{ 'Undo' | translate }}</button>
              }
            </div>
          </section>
        }
      }
    </main>

    @if (pending(); as p) {
      <div class="modal-backdrop">
        <section class="modal">
          <h2>{{ confirmTitle(p.action) | translate }}</h2>
          <p class="muted" style="margin-top: .5rem;">
            <strong>#{{ p.item.reportId }} · {{ p.item.title }}</strong>
          </p>
          <p class="muted" style="margin-top: .75rem;">{{ confirmText(p.action) | translate }}</p>
          <div class="actions">
            <button type="button" class="action-btn" (click)="cancel()">{{ 'Cancel' | translate }}</button>
            <button type="button" class="primary" [disabled]="busy()" (click)="confirm()">{{ 'Confirm' | translate }}</button>
          </div>
        </section>
      </div>
    }
  `,
  styles: [`
    :host { display: block; color: var(--text-main); }
    .wrap { max-width: 1100px; margin: 2rem auto; padding: 0 1rem; display: grid; gap: 1.25rem; }
    .top { display: flex; justify-content: space-between; align-items: flex-end; gap: 1rem; }
    h1, h2 { margin: 0; color: var(--text-main); }
    .muted { color: var(--muted); margin: .25rem 0 0; }
    .small { font-size: .82rem; color: var(--muted); }
    .card { background: var(--surface-solid); border: 1px solid var(--border); border-radius: 20px; padding: 1.5rem; box-shadow: 0 8px 24px rgba(0,0,0,.08); color: var(--text-main); display: grid; gap: .9rem; }
    .tabs { display: flex; gap: .5rem; flex-wrap: wrap; }
    button { padding: .55rem 1rem; border: 1px solid var(--border); border-radius: 999px; background: var(--surface-solid); color: var(--text-main); font-weight: 600; cursor: pointer; font: inherit; }
    button:disabled { opacity: .45; cursor: default; }
    .tab.active { background: var(--accent-red); color: #fff; border-color: var(--accent-red); }
    .primary { background: var(--accent-red); color: #fff; border-color: var(--accent-red); }
    .danger { color: var(--accent-red); border-color: var(--accent-red); }
    .badge { display: inline-block; padding: .2rem .7rem; border-radius: 999px; background: var(--surface); border: 1px solid var(--border); font-size: .8rem; font-weight: 700; color: var(--text-main); }
    .meta { display: flex; flex-wrap: wrap; gap: .5rem; }
    .pair { display: grid; grid-template-columns: 1fr 1fr; gap: 1rem; }
    .side { padding: 1rem; border: 1px solid var(--border); border-radius: 12px; background: var(--surface); }
    .side p { margin: .4rem 0 0; white-space: pre-wrap; overflow-wrap: anywhere; }
    .reason { margin: 0; color: var(--muted); font-size: .9rem; }
    .err { color: var(--accent-red); margin: 0; }
    .ok { color: #22c55e; margin: 0; }
    .warn { margin: 0; padding: .75rem 1rem; border: 1px solid #f59e0b; border-radius: 12px; color: var(--text-main); background: var(--surface); }
    .actions { display: flex; justify-content: flex-end; gap: .5rem; flex-wrap: wrap; }
    .modal-backdrop { position: fixed; inset: 0; background: rgba(28, 25, 23, 0.4); display: grid; place-items: center; z-index: 2000; backdrop-filter: blur(4px); }
    .modal { background: var(--surface-solid); color: var(--text-main); border: 1px solid var(--border); border-radius: 20px; padding: 2rem; width: min(520px, 90vw); box-shadow: 0 24px 70px rgba(40, 35, 27, 0.25); }
    @media (max-width: 720px) { .pair { grid-template-columns: 1fr; } }

    :host-context(.dark-theme) .action-btn {
      background: #50524c !important;
      color: #F7F4E8 !important;
      border-color: rgba(255,255,255,0.18) !important;
    }
    :host-context(.dark-theme) .primary,
    :host-context(.dark-theme) .tab.active { background: #FF767B !important; color: #1a1a1a !important; }
  `]
})
export class DuplicatesPage implements OnInit, OnDestroy {
  private readonly ai = inject(AiApi);
  private readonly reportApi = inject(ReportListApi);
  readonly language = inject(LanguageService);

  protected readonly tabs: Tab[] = [
    { status: 'SUSPECTED', label: 'Needs review' },
    { status: 'MERGED', label: 'Merged' },
    { status: 'REMOVED', label: 'Removed' },
  ];

  protected readonly activeTab = signal<DuplicateStatus>('SUSPECTED');
  protected readonly items = signal<DuplicateItem[]>([]);
  protected readonly categories = signal<Category[]>([]);
  protected readonly aiStatus = signal<AiStatus | null>(null);
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly info = signal('');
  protected readonly pending = signal<{ item: DuplicateItem; action: DuplicateAction } | null>(null);
  protected readonly scan = signal<ScanStatus | null>(null);
  private pollTimer: ReturnType<typeof setInterval> | null = null;

  ngOnInit(): void {
    this.reportApi.getCategories().subscribe((c) => this.categories.set(c));
    this.ai.getStatus().subscribe({
      next: (s) => this.aiStatus.set(s),
      error: () => this.aiStatus.set(null),
    });
    this.load();
    // If a check is already running (page reopened), pick up its progress.
    this.ai.getScanStatus().subscribe({
      next: (s) => {
        this.scan.set(s);
        if (s.running) this.startPolling();
      },
      error: () => this.scan.set(null),
    });
  }

  ngOnDestroy(): void {
    this.stopPolling();
  }

  protected scanRunning(): boolean {
    return this.scan()?.running === true;
  }

  /** The button is disabled only when we know the server cannot run the check. */
  protected canScan(): boolean {
    const s = this.aiStatus();
    return s === null || (s.geminiConfigured && s.duplicateDetectionEnabled);
  }

  /** Rechecks the newest open reports of the sector. Capped and rate limited on the server. */
  protected startScan(): void {
    this.error.set('');
    this.info.set('');
    this.ai.startScan().subscribe({
      next: (s) => {
        this.scan.set(s);
        if (s.running) {
          this.startPolling();
        } else {
          this.load();
        }
      },
      error: (e) => this.error.set(readError(e)),
    });
  }

  private startPolling(): void {
    if (this.pollTimer) return;
    this.pollTimer = setInterval(() => {
      this.ai.getScanStatus().subscribe({
        next: (s) => {
          this.scan.set(s);
          if (!s.running) {
            this.stopPolling();
            this.load();
          }
        },
        error: () => this.stopPolling(),
      });
    }, 2000);
  }

  private stopPolling(): void {
    if (this.pollTimer) {
      clearInterval(this.pollTimer);
      this.pollTimer = null;
    }
  }

  protected selectTab(status: DuplicateStatus): void {
    if (this.activeTab() === status) return;
    this.activeTab.set(status);
    this.info.set('');
    this.load();
  }

  protected categoryName(id: number): string {
    return this.categories().find((c) => c.id === id)?.name ?? `#${id}`;
  }

  protected percent(confidence: number): number {
    return Math.round(confidence * 100);
  }

  protected emptyMessage(): string {
    switch (this.activeTab()) {
      case 'SUSPECTED': return 'Nothing to review right now.';
      case 'MERGED': return 'No reports have been merged.';
      default: return 'No reports have been removed.';
    }
  }

  protected confirmTitle(action: DuplicateAction): string {
    switch (action) {
      case 'merge': return 'Merge this report?';
      case 'remove': return 'Remove this report?';
      default: return 'Restore this report?';
    }
  }

  protected confirmText(action: DuplicateAction): string {
    switch (action) {
      case 'merge': return 'It will be merged into the older report (its photos move there) and the citizen will be notified.';
      case 'remove': return 'It will be removed as a duplicate and the citizen will be notified. You can undo this later.';
      default: return 'The report becomes visible again, gets its photos back, and the citizen will be notified.';
    }
  }

  protected ask(item: DuplicateItem, action: DuplicateAction): void {
    this.error.set('');
    this.pending.set({ item, action });
  }

  protected cancel(): void {
    this.pending.set(null);
  }

  protected confirm(): void {
    const p = this.pending();
    if (!p) return;
    this.act(p.item, p.action);
  }

  protected act(item: DuplicateItem, action: DuplicateAction): void {
    this.busy.set(true);
    this.error.set('');
    this.ai.resolveDuplicate(item.reportId, action).subscribe({
      next: () => {
        this.busy.set(false);
        this.pending.set(null);
        this.info.set(this.doneMessage(action, item.reportId));
        this.load();
      },
      error: (e) => {
        this.busy.set(false);
        this.pending.set(null);
        this.error.set(readError(e));
      },
    });
  }

  private doneMessage(action: DuplicateAction, id: number): string {
    switch (action) {
      case 'merge': return `Report #${id} was merged.`;
      case 'remove': return `Report #${id} was removed.`;
      case 'dismiss': return `Report #${id} is kept as its own report.`;
      default: return `Report #${id} was restored.`;
    }
  }

  private load(): void {
    this.loading.set(true);
    this.ai.getDuplicates(this.activeTab()).subscribe({
      next: (list) => { this.items.set(list); this.loading.set(false); },
      error: (e) => { this.error.set(readError(e)); this.items.set([]); this.loading.set(false); },
    });
  }
}
