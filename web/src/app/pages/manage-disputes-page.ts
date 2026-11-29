import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { Observable } from 'rxjs';

import { DisputeApi } from '../dispute-api';
import { Category, DisputedReport } from '../models';
import { ReportListApi } from '../report-list-api';
import { readError } from '../report-api';
import { LanguageService, TranslatePipe } from '../language';

@Component({
  selector: 'app-manage-disputes-page',
  imports: [DatePipe, TranslatePipe],
  template: `
    <main class="wrap">
      <header>
        <h1>{{ 'Manage Disputes' | translate }}</h1>
        <p class="muted">{{ 'Resolved reports contested by citizens in your sector.' | translate }}</p>
      </header>

      @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
      @if (info()) { <p class="ok" role="status">{{ info() | translate }}</p> }

      @if (loading()) {
        <p class="muted">{{ 'Loading disputes' | translate }}…</p>
      } @else if (disputes().length === 0) {
        <p class="card muted">{{ 'No pending disputes.' | translate }}</p>
      } @else {
        <ul class="list">
          @for (d of disputes(); track d.reportId) {
            <li class="card">
              <div class="head">
                <div>
                  <strong>#{{ d.reportId }} · {{ d.title }}</strong>
                  <div class="small">
                    {{ categoryName(d.categoryId) }} ·
                    {{ d.lastDisputedAt | date: 'short':undefined:language.locale }}
                  </div>
                </div>
                <span class="count">
                  {{ d.disputeCount }} {{ 'citizen(s) dispute this resolution' | translate }}
                </span>
              </div>

              <p class="desc">{{ d.description }}</p>

              @if (d.reasons.length > 0) {
                <button type="button" class="link" (click)="toggleReasons(d.reportId)">
                  {{ (openId() === d.reportId ? 'Hide reasons' : 'Show reasons') | translate }}
                </button>
                @if (openId() === d.reportId) {
                  <div class="reasons">
                    <h3>{{ 'Citizens’ reasons' | translate }}</h3>
                    <ul>
                      @for (reason of d.reasons; track $index) { <li>{{ reason }}</li> }
                    </ul>
                  </div>
                }
              }

              <div class="actions">
                <button type="button" [disabled]="busyId() === d.reportId" (click)="reject(d)">
                  {{ 'Keep as resolved' | translate }}
                </button>
                <button type="button" class="primary" [disabled]="busyId() === d.reportId" (click)="reopen(d)">
                  {{ 'Reopen report' | translate }}
                </button>
              </div>
            </li>
          }
        </ul>
      }
    </main>
  `,
  styles: [`
    :host { display: block; color: var(--text-main); }
    .wrap { max-width: 1000px; margin: 2rem auto; padding: 0 1rem; display: grid; gap: 1.25rem; }
    h1 { margin: 0; font-family: Georgia, serif; }
    h3 { margin: .75rem 0 .35rem; font-size: .95rem; }
    .muted { color: var(--muted); margin: .25rem 0 0; }
    .small { font-size: .82rem; color: var(--muted); }
    .card { background: var(--surface-solid); border: 1px solid var(--border); border-radius: 20px; padding: 1.25rem 1.5rem; box-shadow: 0 8px 24px rgba(0,0,0,.08); }
    .list { list-style: none; padding: 0; margin: 0; display: grid; gap: 1rem; }
    .head { display: flex; justify-content: space-between; align-items: flex-start; gap: 1rem; flex-wrap: wrap; }
    .desc { margin: .75rem 0; }
    .count { padding: .25rem .8rem; border-radius: 999px; background: var(--accent-red); color: #fff; font-size: .82rem; font-weight: 700; }
    .reasons ul { margin: 0; padding-left: 1.2rem; display: grid; gap: .3rem; }
    .actions { display: flex; justify-content: flex-end; gap: .5rem; margin-top: 1rem; flex-wrap: wrap; }
    button { padding: .5rem 1rem; border: 1px solid var(--border); border-radius: 999px; background: var(--surface-solid); color: var(--text-main); font: inherit; font-weight: 600; cursor: pointer; }
    button:disabled { opacity: .45; cursor: default; }
    .primary { background: var(--accent-red); color: #fff; border-color: var(--accent-red); }
    .link { border: 0; background: none; padding: 0; color: var(--accent-red); text-decoration: underline; }
    .err { color: var(--accent-red); margin: 0; }
    .ok { color: #22c55e; margin: 0; }
  `],
})
export class ManageDisputesPage implements OnInit {
  private readonly api = inject(DisputeApi);
  private readonly reportApi = inject(ReportListApi);
  protected readonly language = inject(LanguageService);

  protected readonly disputes = signal<DisputedReport[]>([]);
  protected readonly categories = signal<Category[]>([]);
  protected readonly loading = signal(true);
  protected readonly busyId = signal<number | null>(null);
  protected readonly openId = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly info = signal('');

  ngOnInit(): void {
    this.reportApi.getCategories().subscribe({ next: (c) => this.categories.set(c) });
    this.load();
  }

  protected categoryName(id: number): string {
    return this.categories().find((c) => c.id === id)?.name ?? `#${id}`;
  }

  protected toggleReasons(reportId: number): void {
    this.openId.update((current) => (current === reportId ? null : reportId));
  }

  protected reopen(d: DisputedReport): void {
    this.decide(d, this.api.reopen(d.reportId), 'Report reopened.');
  }

  protected reject(d: DisputedReport): void {
    this.decide(d, this.api.reject(d.reportId), 'Dispute rejected, the report stays resolved.');
  }

  private decide(d: DisputedReport, request: Observable<unknown>, message: string): void {
    this.busyId.set(d.reportId);
    this.error.set('');
    this.info.set('');
    request.subscribe({
      next: () => {
        this.disputes.update((list) => list.filter((item) => item.reportId !== d.reportId));
        this.info.set(message);
        this.busyId.set(null);
      },
      error: (e) => {
        this.error.set(readError(e));
        this.busyId.set(null);
      },
    });
  }

  private load(): void {
    this.api.getPendingDisputes().subscribe({
      next: (list) => {
        this.disputes.set(list);
        this.loading.set(false);
      },
      error: (e) => {
        this.error.set(readError(e));
        this.loading.set(false);
      },
    });
  }
}
