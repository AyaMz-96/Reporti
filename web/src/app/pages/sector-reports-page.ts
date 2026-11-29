import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ReportListApi } from '../report-list-api';
import { AgentApi } from '../agent-api';
import { ReportResponse, ReportStatus } from '../models';
import { readError } from '../report-api';
import { LanguageService, TranslatePipe } from '../language';

const STATUSES: ReportStatus[] = ['RECEIVED', 'IN_PROGRESS', 'RESOLVED', 'REJECTED'];

/** Sector manager: read-only overview of the status of every report in their sector. */
@Component({
  selector: 'app-sector-reports-page',
  imports: [DatePipe, TranslatePipe],
  template: `
    <main class="wrap">
      <header class="top">
        <div>
          <h1>{{ 'Sector reports' | translate }}</h1>
          <p class="muted">{{ 'Follow the status of every report in your sector.' | translate }}</p>
        </div>
      </header>

      @if (error()) { <p class="err">{{ error() }}</p> }

      @if (true) {
        <section class="stats">
          <button type="button" class="card stat" [class.active]="filter() === 'ALL'" (click)="filter.set('ALL')">
            <strong>{{ reports().length }}</strong><span>{{ 'Total' | translate }}</span>
          </button>
          @for (s of statuses; track s) {
            <button type="button" class="card stat" [class.active]="filter() === s" (click)="filter.set(s)">
              <strong>{{ count(s) }}</strong><span>{{ s.replace('_', ' ') | translate }}</span>
            </button>
          }
        </section>

        <section class="card table-card">
          @if (loading()) {
            <p class="muted">{{ 'Loading reports…' | translate }}</p>
          } @else {
            <table>
              <thead>
                <tr>
                  <th>ID</th><th>{{ 'Title' | translate }}</th><th>{{ 'Category' | translate }}</th>
                  <th>{{ 'Priority' | translate }}</th><th>{{ 'Status' | translate }}</th><th>{{ 'Date' | translate }}</th>
                </tr>
              </thead>
              <tbody>
                @for (report of visible(); track report.id) {
                  <tr>
                    <td>{{ report.id }}</td>
                    <td>{{ report.title }}</td>
                    <td>{{ categoryName(report.categoryId) }}</td>
                    <td>{{ report.priority | translate }}</td>
                    <td><span class="badge" [class]="'badge ' + report.status">{{ report.status.replace('_', ' ') | translate }}</span></td>
                    <td>{{ report.createdAt | date: 'short':undefined:language.locale }}</td>
                  </tr>
                } @empty {
                  <tr><td colspan="6" class="muted">{{ 'No reports found.' | translate }}</td></tr>
                }
              </tbody>
            </table>
          }
        </section>
      }
    </main>
  `,
  styles: [`
    :host { display: block; color: var(--text-main); }
    .wrap { max-width: 1100px; margin: 2rem auto; padding: 0 1rem; display: grid; gap: 1.25rem; }
    h1 { margin: 0; color: var(--text-main); }
    .muted { color: var(--muted); margin: .25rem 0 0; }
    .err { color: var(--accent-red); margin: 0; }
    .card { background: var(--surface-solid); border: 1px solid var(--border); border-radius: 20px; padding: 1.5rem; box-shadow: 0 8px 24px rgba(0,0,0,.08); color: var(--text-main); }
    .stats { display: grid; gap: 1rem; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); }
    .stat { display: grid; gap: .25rem; text-align: center; cursor: pointer; font: inherit; }
    .stat strong { font-size: 2rem; color: var(--accent-red); }
    .stat span { color: var(--muted); font-weight: 600; }
    .stat.active { outline: 2px solid var(--accent-red); }
    .table-card { overflow-x: auto; }
    table { width: 100%; border-collapse: collapse; }
    th, td { text-align: left; padding: .75rem .6rem; border-bottom: 1px solid var(--border); color: var(--text-main); }
    th { font-size: .8rem; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); }
    .badge { display: inline-block; padding: .2rem .7rem; border-radius: 999px; background: var(--surface); border: 1px solid var(--border); font-size: .8rem; font-weight: 700; }
    .badge.IN_PROGRESS { border-color: #f59e0b; }
    .badge.RESOLVED { border-color: #22c55e; }
    .badge.REJECTED { border-color: var(--accent-red); }
  `],
})
export class SectorReportsPage implements OnInit {
  private readonly reportApi = inject(ReportListApi);
  private readonly agentApi = inject(AgentApi);
  readonly language = inject(LanguageService);

  protected readonly statuses = STATUSES;
  protected readonly reports = signal<ReportResponse[]>([]);
  protected readonly categories = signal<any[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly filter = signal<'ALL' | ReportStatus>('ALL');
  protected readonly visible = computed(() =>
    this.filter() === 'ALL' ? this.reports() : this.reports().filter((r) => r.status === this.filter()),
  );

  ngOnInit(): void {
    this.reportApi.getCategories().subscribe((c) => this.categories.set(c));
    this.loading.set(true);
    this.agentApi.getSectorReports().subscribe({
      next: (list) => { this.reports.set(list); this.loading.set(false); },
      error: (e) => { this.error.set(readError(e)); this.loading.set(false); },
    });
  }

  protected count(status: ReportStatus): number {
    return this.reports().filter((r) => r.status === status).length;
  }

  protected categoryName(id: number): string {
    return this.categories().find((c) => c.id === id)?.name ?? `#${id}`;
  }
}
