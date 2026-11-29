export interface Category {
  id: number;
  name: string;
  description: string | null;
}

export interface Sector {
  id: number;
  name: string;
  zone: string | null;
}

export type ReportStatus = 'RECEIVED' | 'IN_PROGRESS' | 'RESOLVED' | 'REJECTED';
export type PriorityLevel = 'URGENT' | 'NORMAL' | 'LOW';

export interface CreateReportRequest {
  title: string;
  description: string;
  latitude: number;
  longitude: number;
  categoryId: number;
  sectorId: number;
  priority?: PriorityLevel;
}

export interface ReportResponse {
  id: number;
  title: string;
  description: string;
  status: ReportStatus;
  priority: PriorityLevel;
  latitude: number;
  longitude: number;
  categoryId: number;
  sectorId: number;
  createdAt: string;
  mediaUrls: string[];
}

export interface AssignmentRequest {
  id: number;
  reportId: number;
  reportTitle: string;
  categoryId: number;
  sectorId: number;
  priority: PriorityLevel;
  agentId: string;
  agentName: string | null;
  status: 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'CANCELLED';
  createdAt: string;
}

export interface ReportComment {
  id: number;
  reportId: number;
  authorId: string;
  authorName: string | null;
  content: string;
  createdAt: string;
}

export type NotificationType =
  | 'STATUS_CHANGED'
  | 'NEW_COMMENT'
  | 'ASSIGNED'
  | 'URGENT_UPDATE'
  | 'NEW_REPORT'
  | 'DISPUTE'
  | 'AGENT_REFUSAL'
  | 'SYSTEM_ALERT'
  | 'DUPLICATE_MERGED'
  | 'DUPLICATE_REMOVED'
  | 'DUPLICATE_RESTORED';

export interface AppNotification {
  id: number;
  message: string;
  createdAt: string;
  isRead: boolean;
  type?: NotificationType;
  reportId?: number;
}

// ---------- AI features ----------

/** One available agent, ranked for a given report (best first). */
export interface AgentRecommendation {
  agentId: string;
  fullName: string | null;
  email: string | null;
  /** 0-100: category match 40 + sector match 30 + workload up to 30. */
  score: number;
  categoryMatch: boolean;
  sectorMatch: boolean;
  openTasks: number;
  /** Covers both the report's category and sector. */
  eligible: boolean;
  /** The single suggested agent (always an eligible one). */
  best: boolean;
}

export interface AgentRecommendations {
  reportId: number;
  bestAgentId: string | null;
  recommendations: AgentRecommendation[];
}

export type DuplicateStatus = 'SUSPECTED' | 'MERGED' | 'REMOVED' | 'DISMISSED';
export type DuplicateAction = 'merge' | 'remove' | 'dismiss' | 'undo';

/** A report flagged as a duplicate, next to the report it duplicates. */
export interface DuplicateItem {
  reportId: number;
  title: string;
  description: string;
  categoryId: number;
  sectorId: number;
  createdAt: string;
  status: DuplicateStatus;
  confidence: number | null;
  reason: string | null;
  primaryReportId: number | null;
  primaryTitle: string | null;
  primaryStatus: ReportStatus | null;
  distanceMeters: number | null;
}

export interface AiStatus {
  geminiConfigured: boolean;
  duplicateDetectionEnabled: boolean;
}

/** Progress / result of the manual "Check for duplicates now" run for the manager's sector. */
export interface ScanStatus {
  running: boolean;
  /** Reports queued for this check. */
  total: number;
  processed: number;
  /** How many reports actually needed a Gemini call. */
  geminiCalls: number;
  merged: number;
  removed: number;
  flagged: number;
  failed: number;
  startedAt: string | null;
  finishedAt: string | null;
}

/** AI translation of a report's title and description into the reader's language. */
export interface ReportTranslation {
  reportId: number;
  targetLang: string;
  /** ISO code of the language the report was written in, when known. */
  sourceLang: string | null;
  /** True when the report is already written in the reader's language (title/description are then null). */
  sameLanguage: boolean;
  title: string | null;
  description: string | null;
  cached: boolean;
}
