import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ReportListApi } from '../report-list-api';
import { AgentApi } from '../agent-api';
import { AiApi } from '../ai-api';
import { AgentRecommendation, AssignmentRequest, ReportResponse } from '../models';
import { readError } from '../report-api';
import { AuthApi } from '../auth/auth-api';
import { LanguageService, TranslatePipe } from '../language';

@Component({
  selector: 'app-report-assignment-page',
  imports: [DatePipe, TranslatePipe],
  template: `
    <main class="wrap">
      <header class="top">
        <div>
          @if (auth.isSectorManager()) {
            <h1>{{ 'Report Assignments' | translate }}</h1>
            <p class="muted">{{ 'Assign available agents to pending reports' | translate }}</p>
          } @else {
            <h1>{{ 'Available for me' | translate }}</h1>
            <p class="muted">{{ 'Tasks you are fit to take up' | translate }}</p>
          }
        </div>
      </header>

      @if (error()) { <p class="err">{{ error() }}</p> }
      @if (info()) { <p class="ok">{{ info() }}</p> }

      @if (auth.isSectorManager()) {
        <!-- ============ SECTOR MANAGER: dispatch ============ -->
        <section class="card table-card">
          @if (loading()) {
            <p class="muted">{{ 'Loading reports…' | translate }}</p>
          } @else {
            <table>
              <thead><tr><th>ID</th><th>{{ 'Title' | translate }}</th><th>{{ 'Category' | translate }}</th><th>{{ 'Status' | translate }}</th><th>{{ 'Date' | translate }}</th><th></th></tr></thead>
              <tbody>
                @for (report of reports(); track report.id) {
                  <tr>
                    <td>{{ report.id }}</td>
                    <td>{{ report.title }}</td>
                    <td>{{ categoryName(report.categoryId) }}</td>
                    <td>
                      <span class="badge">{{ report.status.replace('_', ' ') | translate }}</span>
                      @if (pendingFor(report.id); as pending) {
                        <div class="small">{{ 'Awaiting' | translate }} {{ pending.agentName || pending.agentId }}</div>
                      }
                    </td>
                    <td>{{ report.createdAt | date: 'short':undefined:language.locale }}</td>
                    <td>
                      <button type="button" class="primary" (click)="openAssign(report)" [disabled]="report.status !== 'RECEIVED'">
                        {{ (pendingFor(report.id) ? 'Change agent' : 'Assign Agent') | translate }}
                      </button>
                    </td>
                  </tr>
                } @empty {
                  <tr><td colspan="6" class="muted">{{ 'No reports found.' | translate }}</td></tr>
                }
              </tbody>
            </table>
          }
        </section>
      } @else {
        <!-- ============ AGENT: claim flow ============ -->
        @if (profileEmpty()) {
          <section class="card">
            <p class="muted">
              {{ 'Your profile has no categories or sector configured yet. Set them up on your' | translate }}
              <a routerLink="/account">{{ 'Account page' | translate }}</a> {{ "to see reports you're fit for." | translate }}
            </p>
          </section>
        }

        @if (myRequests().length > 0) {
          <section class="card">
            <h2>{{ 'Assignment requests' | translate }}</h2>
            <p class="muted">{{ 'Reports your sector manager asks you to take' | translate }}</p>
            <ul class="task-list">
              @for (req of myRequests(); track req.id) {
                <li>
                  <div>
                    <strong>#{{ req.reportId }} · {{ req.reportTitle }}</strong>
                    <div class="small">{{ categoryName(req.categoryId) }} · {{ sectorName(req.sectorId) }} · {{ req.priority | translate }}</div>
                  </div>
                  <div class="actions" style="margin: 0;">
                    <button type="button" class="action-btn" [disabled]="answering()" (click)="decline(req)">{{ 'Decline' | translate }}</button>
                    <button type="button" class="primary" [disabled]="answering()" (click)="accept(req)">{{ 'Accept' | translate }}</button>
                  </div>
                </li>
              }
            </ul>
          </section>
        }

        <section class="card">
          <h2>{{ 'Available for you' | translate }}</h2>
          <p class="muted">{{ 'Reports you can take up right now' | translate }}</p>
          @if (availableLoading()) {
            <p class="muted" style="margin-top: 1rem;">{{ 'Loading…' | translate }}</p>
          } @else if (myAvailable().length === 0) {
            <p class="muted" style="margin-top: 1rem;">{{ 'No new reports match your profile right now.' | translate }}</p>
          } @else {
            <ul class="task-list">
              @for (report of myAvailable(); track report.id) {
                <li>
                  <div>
                    <strong>#{{ report.id }} · {{ report.title }}</strong>
                    <div class="small">{{ categoryName(report.categoryId) }} · {{ sectorName(report.sectorId) }} · {{ report.createdAt | date: 'short':undefined:language.locale }}</div>
                  </div>
                  <button type="button" class="primary" (click)="openTake(report)">{{ 'Take this task' | translate }}</button>
                </li>
              }
            </ul>
          }
        </section>

        <section class="card">
          <h2>{{ 'Your active tasks' | translate }}</h2>
          <p class="muted">{{ 'Reports you have already taken up' | translate }}</p>
          @if (activeLoading()) {
            <p class="muted" style="margin-top: 1rem;">{{ 'Loading…' | translate }}</p>
          } @else if (myActive().length === 0) {
            <p class="muted" style="margin-top: 1rem;">{{ "You haven't taken any tasks yet." | translate }}</p>
          } @else {
            <ul class="task-list">
              @for (report of myActive(); track report.id) {
                <li>
                  <div>
                    <strong>#{{ report.id }} · {{ report.title }}</strong>
                    <div class="small">{{ categoryName(report.categoryId) }} · {{ sectorName(report.sectorId) }} · <span class="badge">{{ report.status.replace('_', ' ') | translate }}</span></div>
                  </div>
                </li>
              }
            </ul>
          }
        </section>
      }
    </main>

    <!-- ============ SECTOR MANAGER modal: pick agent ============ -->
    @if (assigningReport()) {
      <div class="modal-backdrop">
        <section class="modal modal-wide">
          <h2>{{ 'Proposed Agents' | translate }}</h2>
          <p class="muted">{{ 'Report:' | translate }} <strong>{{ assigningReport()?.title }}</strong> · {{ 'Category:' | translate }} <strong>{{ categoryName(assigningReport()!.categoryId) }}</strong> · {{ 'Sector:' | translate }} <strong>{{ sectorName(assigningReport()!.sectorId) }}</strong></p>
          @if (agentsLoading()) {
            <p class="muted" style="margin-top: 1rem;">{{ 'Loading available agents…' | translate }}</p>
          } @else if (recommendations().length > 0) {
            <p class="ai-note">✨ {{ 'Ranked by category, sector and current workload' | translate }}</p>
            <ul class="task-list">
              @for (rec of eligibleRecommendations(); track rec.agentId) {
                <li [class.best]="rec.best">
                  <div>
                    <strong>{{ rec.fullName || rec.email }}</strong>
                    @if (rec.best) { <span class="badge best-badge">{{ 'Recommended' | translate }}</span> }
                    <div class="small">{{ rec.email }}</div>
                    <div class="chips">
                      <span class="chip">{{ 'Score' | translate }} {{ rec.score }}/100</span>
                      <span class="chip good">✓ {{ 'Category match' | translate }}</span>
                      <span class="chip good">✓ {{ 'Sector match' | translate }}</span>
                      <span class="chip">
                        @if (rec.openTasks === 0) { {{ 'No open tasks' | translate }} } @else { {{ rec.openTasks }} {{ 'open tasks' | translate }} }
                      </span>
                    </div>
                  </div>
                  <button type="button" [class.primary]="rec.best" [disabled]="sending()" (click)="assign(rec.agentId, rec.fullName || rec.email || '')">{{ 'Send request' | translate }}</button>
                </li>
              } @empty {
                <li><span class="muted">{{ "No available agents match this report's category and sector." | translate }}</span></li>
              }
            </ul>
            @if (otherRecommendations().length > 0) {
              <details class="others">
                <summary>{{ 'Other available agents' | translate }} ({{ otherRecommendations().length }})</summary>
                <ul class="task-list">
                  @for (rec of otherRecommendations(); track rec.agentId) {
                    <li>
                      <div>
                        <strong>{{ rec.fullName || rec.email }}</strong>
                        <div class="small">{{ rec.email }}</div>
                        <div class="chips">
                          <span class="chip">{{ 'Score' | translate }} {{ rec.score }}/100</span>
                          <span class="chip" [class.good]="rec.categoryMatch">{{ rec.categoryMatch ? '✓' : '✗' }} {{ 'Category match' | translate }}</span>
                          <span class="chip" [class.good]="rec.sectorMatch">{{ rec.sectorMatch ? '✓' : '✗' }} {{ 'Sector match' | translate }}</span>
                        </div>
                      </div>
                      <button type="button" [disabled]="sending()" (click)="assign(rec.agentId, rec.fullName || rec.email || '')">{{ 'Send request' | translate }}</button>
                    </li>
                  }
                </ul>
              </details>
            }
          } @else {
            @if (aiUnavailable()) {
              <p class="small" style="margin-top: 1rem;">{{ 'AI recommendation unavailable: showing the agents that match the category and sector.' | translate }}</p>
            }
            @if (availableAgents().length === 0) {
              <p class="muted" style="margin-top: 1rem;">{{ "No available agents match this report's category and sector." | translate }}</p>
            } @else {
              <ul class="task-list">
                @for (agent of availableAgents(); track agent.id) {
                  <li>
                    <div>
                      <strong>{{ agent.user_metadata?.full_name || agent.email }}</strong>
                      <div class="small">{{ agent.email }}</div>
                    </div>
                    <button type="button" class="primary" [disabled]="sending()" (click)="assign(agent.id, agent.user_metadata?.full_name || agent.email)">{{ 'Send request' | translate }}</button>
                  </li>
                }
              </ul>
            }
          }
          <div class="actions">
            <button type="button" class="action-btn" (click)="closeAssign()">{{ 'Cancel' | translate }}</button>
          </div>
        </section>
      </div>
    }

    <!-- ============ AGENT modal: confirm take ============ -->
    @if (confirmingTake()) {
      <div class="modal-backdrop">
        <section class="modal">
          <h2>{{ 'Take this task?' | translate }}</h2>
          <p class="muted" style="margin-top: .5rem;">
            {{ 'You are about to take:' | translate }}<br>
            <strong>#{{ confirmingTake()!.id }} · {{ confirmingTake()!.title }}</strong><br>
            <span class="small">{{ categoryName(confirmingTake()!.categoryId) }} · {{ sectorName(confirmingTake()!.sectorId) }}</span>
          </p>
          <p class="muted" style="margin-top: .75rem;">{{ 'The report will be assigned to you and its status will become IN PROGRESS.' | translate }}</p>
          <div class="actions" style="margin-top: 1rem; gap: .5rem;">
            <button type="button" class="action-btn" (click)="closeTake()">{{ 'Cancel' | translate }}</button>
            <button type="button" class="primary" [disabled]="claiming()" (click)="confirmTake()">
              {{ (claiming() ? 'Taking…' : 'Yes, take it') | translate }}
            </button>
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
    .card { background: var(--surface-solid); border: 1px solid var(--border); border-radius: 20px; padding: 1.5rem; box-shadow: 0 8px 24px rgba(0,0,0,.08); color: var(--text-main); }
    .card + .card { margin-top: 0; }
    .table-card { overflow-x: auto; }
    button { padding: .55rem 1rem; border: 1px solid var(--border); border-radius: 999px; background: var(--surface-solid); color: var(--text-main); font-weight: 600; cursor: pointer; font: inherit; }
    button:disabled { opacity: .45; cursor: default; }
    .primary { background: var(--accent-red); color: #fff; border-color: var(--accent-red); }
    .danger { color: var(--accent-red); border-color: var(--accent-red); }
    table { width: 100%; border-collapse: collapse; }
    th, td { text-align: left; padding: .75rem .6rem; border-bottom: 1px solid var(--border); color: var(--text-main); }
    th { font-size: .8rem; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); }
    .badge { display: inline-block; padding: .2rem .7rem; border-radius: 999px; background: var(--surface); border: 1px solid var(--border); font-size: .8rem; font-weight: 700; color: var(--text-main); }
    .err { color: var(--accent-red); margin: 0; }
    .ok { color: #22c55e; margin: 0; }
    a { color: var(--accent-red); font-weight: 600; }
    .task-list { list-style: none; padding: 0; margin: 1rem 0 0; display: grid; gap: .75rem; }
    .task-list li { display: flex; justify-content: space-between; align-items: center; gap: 1rem; padding: 1rem; border: 1px solid var(--border); border-radius: 12px; background: var(--surface); color: var(--text-main); }
    .modal-backdrop { position: fixed; inset: 0; background: rgba(28, 25, 23, 0.4); display: grid; place-items: center; z-index: 2000; backdrop-filter: blur(4px); }
    .modal { background: var(--surface-solid); color: var(--text-main); border: 1px solid var(--border); border-radius: 20px; padding: 2rem; width: min(520px, 90vw); box-shadow: 0 24px 70px rgba(40, 35, 27, 0.25); }
    .modal-wide { width: min(640px, 92vw); max-height: 88vh; overflow-y: auto; }
    .actions { display: flex; justify-content: flex-end; gap: .5rem; margin-top: 1rem; }
    .ai-note { margin: .75rem 0 0; font-size: .85rem; color: var(--muted); }
    .task-list li.best { border-color: var(--accent-red); box-shadow: 0 0 0 1px var(--accent-red) inset; }
    .best-badge { margin-inline-start: .5rem; background: var(--accent-red); color: #fff; border-color: var(--accent-red); }
    .chips { display: flex; flex-wrap: wrap; gap: .35rem; margin-top: .45rem; }
    .chip { display: inline-block; padding: .1rem .55rem; border-radius: 999px; border: 1px solid var(--border); font-size: .75rem; color: var(--muted); background: var(--surface-solid); }
    .chip.good { color: #16a34a; border-color: #16a34a; }
    .others { margin-top: 1rem; }
    .others summary { cursor: pointer; font-weight: 600; color: var(--muted); }

    :host-context(.dark-theme) .action-btn {
      background: #50524c !important;
      color: #F7F4E8 !important;
      border-color: rgba(255,255,255,0.18) !important;
    }
    :host-context(.dark-theme) .primary { background: #FF767B !important; color: #1a1a1a !important; }
  `]
})
export class ReportAssignmentPage implements OnInit {
  private readonly reportApi = inject(ReportListApi);
  private readonly agentApi = inject(AgentApi);
  private readonly aiApi = inject(AiApi);
  protected readonly auth = inject(AuthApi);
  readonly language = inject(LanguageService);

  // Sector manager
  protected readonly reports = signal<ReportResponse[]>([]);
  protected readonly loading = signal(false);
  protected readonly assigningReport = signal<ReportResponse | null>(null);
  protected readonly availableAgents = signal<any[]>([]);
  protected readonly agentsLoading = signal(false);
  protected readonly recommendations = signal<AgentRecommendation[]>([]);
  protected readonly aiUnavailable = signal(false);
  protected readonly sending = signal(false);
  protected readonly pendingRequests = signal<AssignmentRequest[]>([]);

  // Agent
  protected readonly myAvailable = signal<ReportResponse[]>([]);
  protected readonly myActive = signal<ReportResponse[]>([]);
  protected readonly availableLoading = signal(false);
  protected readonly activeLoading = signal(false);
  protected readonly myRequests = signal<AssignmentRequest[]>([]);
  protected readonly answering = signal(false);
  protected readonly confirmingTake = signal<ReportResponse | null>(null);
  protected readonly claiming = signal(false);

  // Shared
  protected readonly error = signal('');
  protected readonly info = signal('');
  protected readonly categories = signal<any[]>([]);
  protected readonly sectors = signal<any[]>([]);

  ngOnInit(): void {
    this.reportApi.getCategories().subscribe((c) => this.categories.set(c));
    this.reportApi.getSectors().subscribe((s) => this.sectors.set(s));
    if (this.auth.isSectorManager()) {
      this.loadAdmin();
    } else {
      this.loadAgent();
    }
  }

  protected categoryName(id: number): string { return this.categories().find((c) => c.id === id)?.name ?? `#${id}`; }
  protected sectorName(id: number): string { return this.sectors().find((s) => s.id === id)?.name ?? `#${id}`; }
  protected profileEmpty(): boolean {
    const u = this.auth.user();
    if (!u) return true;
    return u.categoryIds.length === 0 && u.sectorId == null;
  }

  // ----- SECTOR MANAGER -----
  private loadAdmin(): void {
    this.loading.set(true);
    this.agentApi.getSectorReports().subscribe({
      next: (list) => { this.reports.set(list); this.loading.set(false); },
      error: (e) => { this.error.set(readError(e)); this.loading.set(false); }
    });
    this.agentApi.getSectorRequests().subscribe({
      next: (list) => this.pendingRequests.set(list),
      error: (e) => this.error.set(readError(e)),
    });
  }
  protected pendingFor(reportId: number): AssignmentRequest | undefined {
    return this.pendingRequests().find((r) => r.reportId === reportId);
  }
  /** Agents of the sector who cover the report's category. */
  protected eligibleRecommendations(): AgentRecommendation[] {
    return this.recommendations().filter((r) => r.eligible);
  }
  protected otherRecommendations(): AgentRecommendation[] {
    return this.recommendations().filter((r) => !r.eligible);
  }
  protected openAssign(report: ReportResponse): void {
    this.assigningReport.set(report);
    this.agentsLoading.set(true);
    this.aiUnavailable.set(false);
    this.recommendations.set([]);
    this.availableAgents.set([]);
    // Ask for the ranked recommendation first; if it fails, fall back to the plain list of matching agents.
    this.aiApi.getAgentRecommendations(report.id).subscribe({
      next: (result) => { this.recommendations.set(result.recommendations); this.agentsLoading.set(false); },
      error: () => {
        this.aiUnavailable.set(true);
        this.agentApi.getAvailableAgents(report.categoryId, report.sectorId).subscribe({
          next: (agents) => { this.availableAgents.set(agents); this.agentsLoading.set(false); },
          error: (e) => { this.error.set(readError(e)); this.agentsLoading.set(false); }
        });
      }
    });
  }
  protected closeAssign(): void {
    this.assigningReport.set(null);
    this.availableAgents.set([]);
    this.recommendations.set([]);
    this.aiUnavailable.set(false);
  }
  protected assign(agentId: string, name: string): void {
    const report = this.assigningReport();
    if (!report) return;
    this.sending.set(true);
    this.error.set('');
    this.agentApi.assignReport(report.id, agentId).subscribe({
      next: () => {
        this.info.set(`Request sent to ${name}. Report #${report.id} will be assigned once they accept.`);
        this.sending.set(false);
        this.closeAssign();
        this.loadAdmin();
      },
      error: (e) => { this.sending.set(false); this.error.set(readError(e)); },
    });
  }

  // ----- AGENT -----
  private loadAgent(): void {
    this.availableLoading.set(true);
    this.agentApi.getMyAvailable().subscribe({
      next: (list) => { this.myAvailable.set(list); this.availableLoading.set(false); },
      error: (e) => { this.error.set(readError(e)); this.availableLoading.set(false); }
    });
    this.agentApi.getMyRequests().subscribe({
      next: (list) => this.myRequests.set(list),
      error: (e) => this.error.set(readError(e)),
    });
    this.activeLoading.set(true);
    this.agentApi.getMyActive().subscribe({
      next: (list) => { this.myActive.set(list); this.activeLoading.set(false); },
      error: (e) => { this.error.set(readError(e)); this.activeLoading.set(false); }
    });
  }
  protected accept(req: AssignmentRequest): void {
    this.answering.set(true);
    this.error.set('');
    this.agentApi.acceptRequest(req.id).subscribe({
      next: () => {
        this.answering.set(false);
        this.info.set(`You accepted report #${req.reportId}. It's now IN PROGRESS.`);
        this.loadAgent();
      },
      error: (e) => { this.answering.set(false); this.error.set(readError(e)); this.loadAgent(); },
    });
  }
  protected decline(req: AssignmentRequest): void {
    this.answering.set(true);
    this.error.set('');
    this.agentApi.declineRequest(req.id).subscribe({
      next: () => {
        this.answering.set(false);
        this.info.set(`You declined report #${req.reportId}.`);
        this.loadAgent();
      },
      error: (e) => { this.answering.set(false); this.error.set(readError(e)); this.loadAgent(); },
    });
  }
  protected openTake(report: ReportResponse): void { this.confirmingTake.set(report); this.error.set(''); }
  protected closeTake(): void { this.confirmingTake.set(null); }
  protected confirmTake(): void {
    const report = this.confirmingTake();
    if (!report) return;
    this.claiming.set(true);
    this.error.set('');
    this.agentApi.claimReport(report.id).subscribe({
      next: () => {
        this.claiming.set(false);
        this.info.set(`You took report #${report.id}. It's now IN PROGRESS.`);
        this.closeTake();
        this.loadAgent();
      },
      error: (e) => { this.claiming.set(false); this.error.set(readError(e)); },
    });
  }
}
