package com.example.Reporti.ai;

import com.example.Reporti.model.AssignmentRequest;
import com.example.Reporti.model.AssignmentRequestStatus;
import com.example.Reporti.model.Category;
import com.example.Reporti.model.DuplicateStatus;
import com.example.Reporti.model.Report;
import com.example.Reporti.model.ReportStatus;
import com.example.Reporti.repository.AssignmentRequestRepository;
import com.example.Reporti.repository.CategoryRepository;
import com.example.Reporti.repository.ReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;

/**
 * Looks for duplicates of reports.
 *
 * Two ways to run it, both using exactly the same check:
 *  - automatically for every newly created report (background, after the report is saved);
 *  - manually, from the "Check for duplicates now" button: it rechecks the newest open, unassigned
 *    reports of ONE sector. The number of reports per run is capped and runs are rate limited, so the
 *    button cannot burn through the Gemini quota.
 *
 * It deliberately holds NO database transaction while waiting for Gemini (the connection pool is tiny).
 * If anything goes wrong the report simply stays as it is: the AI can never block or lose a report.
 */
@Service
public class DuplicateDetectionService {

    /** Progress / result of the manual check of one sector. */
    public record ScanStatus(boolean running, int total, int processed, int geminiCalls,
                             int merged, int removed, int flagged, int failed,
                             OffsetDateTime startedAt, OffsetDateTime finishedAt) {

        static ScanStatus idle() {
            return new ScanStatus(false, 0, 0, 0, 0, 0, 0, 0, null, null);
        }

        ScanStatus afterCheck(CheckOutcome outcome) {
            DuplicateStatus r = outcome.result();
            return new ScanStatus(running, total, processed + 1,
                    geminiCalls + (outcome.askedGemini() ? 1 : 0),
                    merged + (r == DuplicateStatus.MERGED ? 1 : 0),
                    removed + (r == DuplicateStatus.REMOVED ? 1 : 0),
                    flagged + (r == DuplicateStatus.SUSPECTED ? 1 : 0),
                    failed, startedAt, finishedAt);
        }

        ScanStatus afterFailure() {
            return new ScanStatus(running, total, processed + 1, geminiCalls, merged, removed, flagged,
                    failed + 1, startedAt, finishedAt);
        }

        ScanStatus finished() {
            return new ScanStatus(false, total, processed, geminiCalls, merged, removed, flagged, failed,
                    startedAt, OffsetDateTime.now());
        }
    }

    /** What one check did: whether Gemini was consulted and what became of the report (null = nothing). */
    record CheckOutcome(boolean askedGemini, DuplicateStatus result) {
        static final CheckOutcome SKIPPED = new CheckOutcome(false, null);
    }

    private static final Logger log = LoggerFactory.getLogger(DuplicateDetectionService.class);
    private static final int MAX_CANDIDATES = 5;

    private final ReportRepository reportRepository;
    private final CategoryRepository categoryRepository;
    private final AssignmentRequestRepository requestRepository;
    private final GeminiClient gemini;
    private final DuplicateJudge judge;
    private final DuplicateResolutionService resolution;
    private final TaskExecutor executor;

    private final boolean enabled;
    private final double radiusMeters;
    private final long windowHours;
    private final AutoAction autoAction;
    private final DuplicatePolicy policy;
    private final int scanMaxReports;
    private final long scanCooldownSeconds;

    private final Map<Integer, ScanStatus> scans = new ConcurrentHashMap<>();

    public DuplicateDetectionService(
            ReportRepository reportRepository,
            CategoryRepository categoryRepository,
            AssignmentRequestRepository requestRepository,
            GeminiClient gemini,
            DuplicateJudge judge,
            DuplicateResolutionService resolution,
            @Qualifier("aiExecutor") TaskExecutor executor,
            @Value("${ai.duplicates.enabled:true}") boolean enabled,
            @Value("${ai.duplicates.radius-meters:500}") double radiusMeters,
            @Value("${ai.duplicates.window-hours:72}") long windowHours,
            @Value("${ai.duplicates.auto-action:MERGE}") String autoAction,
            @Value("${ai.duplicates.auto-confidence:0.85}") double autoConfidence,
            @Value("${ai.duplicates.review-confidence:0.60}") double reviewConfidence,
            @Value("${ai.duplicates.scan-max-reports:30}") int scanMaxReports,
            @Value("${ai.duplicates.scan-cooldown-seconds:30}") long scanCooldownSeconds) {
        this.reportRepository = reportRepository;
        this.categoryRepository = categoryRepository;
        this.requestRepository = requestRepository;
        this.gemini = gemini;
        this.judge = judge;
        this.resolution = resolution;
        this.executor = executor;
        this.enabled = enabled;
        this.radiusMeters = radiusMeters;
        this.windowHours = windowHours;
        this.autoAction = AutoAction.parse(autoAction);
        this.policy = new DuplicatePolicy(autoConfidence, reviewConfidence);
        this.scanMaxReports = Math.max(1, scanMaxReports);
        this.scanCooldownSeconds = Math.max(0, scanCooldownSeconds);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isReady() {
        return enabled && gemini.isConfigured();
    }

    // ------------------------------------------------------------------ automatic (new report)

    /** Called after the report's transaction has committed. */
    @Async("aiExecutor")
    @TransactionalEventListener(fallbackExecution = true)
    public void onReportCreated(ReportCreatedEvent event) {
        try {
            check(event.reportId());
        } catch (RuntimeException e) {
            // Includes GeminiClient.GeminiException: the report just stays as submitted.
            log.warn("Duplicate check skipped for report {}: {}", event.reportId(), e.getMessage());
        }
    }

    // ------------------------------------------------------------------ manual (button)

    public ScanStatus scanStatus(Integer sectorId) {
        return scans.getOrDefault(sectorId, ScanStatus.idle());
    }

    /**
     * Starts rechecking the newest open, unassigned reports of the sector in the background.
     * Refused while a check is already running, during the cooldown, or when the AI is not available.
     */
    public ScanStatus startScan(Integer sectorId) {
        if (!enabled) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate detection is switched off on the server");
        }
        if (!gemini.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No Gemini API key is configured on the server");
        }
        List<Long> subjects = scanSubjects(sectorId);

        synchronized (scans) {
            ScanStatus previous = scans.get(sectorId);
            if (previous != null && previous.running()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A duplicate check is already running");
            }
            if (previous != null && previous.finishedAt() != null
                    && previous.finishedAt().plusSeconds(scanCooldownSeconds).isAfter(OffsetDateTime.now())) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Please wait a few seconds before checking again");
            }
            OffsetDateTime now = OffsetDateTime.now();
            if (subjects.isEmpty()) {
                ScanStatus empty = new ScanStatus(false, 0, 0, 0, 0, 0, 0, 0, now, now);
                scans.put(sectorId, empty);
                return empty;
            }
            ScanStatus started = new ScanStatus(true, subjects.size(), 0, 0, 0, 0, 0, 0, now, null);
            scans.put(sectorId, started);
            try {
                executor.execute(() -> runScan(sectorId, subjects));
            } catch (RejectedExecutionException e) {
                scans.put(sectorId, started.finished());
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The AI queue is full, try again shortly");
            }
            return started;
        }
    }

    private void runScan(Integer sectorId, List<Long> subjects) {
        try {
            for (Long reportId : subjects) {
                try {
                    CheckOutcome outcome = check(reportId);
                    scans.computeIfPresent(sectorId, (k, s) -> s.afterCheck(outcome));
                } catch (RuntimeException e) {
                    log.warn("Manual duplicate check failed for report {}: {}", reportId, e.getMessage());
                    scans.computeIfPresent(sectorId, (k, s) -> s.afterFailure());
                }
            }
        } finally {
            scans.computeIfPresent(sectorId, (k, s) -> s.finished());
        }
    }

    /**
     * The newest reports of the sector that can still be merged away: received, not assigned, no pending
     * request to an agent, never flagged. Oldest first, so a chain A <- B <- C always resolves to A.
     */
    private List<Long> scanSubjects(Integer sectorId) {
        List<Report> open = reportRepository.findByArchivedFalseOrderByCreatedAtDesc().stream()
                .filter(r -> r.getSectorId() != null && r.getSectorId().longValue() == sectorId)
                .filter(r -> r.getStatus() == ReportStatus.RECEIVED && r.getAgentId() == null
                        && r.getDuplicateStatus() == null)
                .toList();
        if (open.isEmpty()) {
            return List.of();
        }
        Set<Long> withPendingRequest = requestRepository
                .findByReportIdInAndStatus(open.stream().map(Report::getId).toList(), AssignmentRequestStatus.PENDING)
                .stream().map(AssignmentRequest::getReportId).collect(Collectors.toSet());
        return open.stream()
                .filter(r -> !withPendingRequest.contains(r.getId()))
                .limit(scanMaxReports)
                .map(Report::getId)
                .sorted()
                .toList();
    }

    // ------------------------------------------------------------------ the check itself

    CheckOutcome check(Long reportId) {
        if (!enabled) {
            return CheckOutcome.SKIPPED;
        }
        if (!gemini.isConfigured()) {
            log.info("GEMINI_API_KEY is not set: duplicate check skipped for report {}", reportId);
            return CheckOutcome.SKIPPED;
        }
        Report report = reportRepository.findById(reportId).orElse(null);
        if (report == null || report.isArchived() || report.getDuplicateStatus() != null) {
            return CheckOutcome.SKIPPED;
        }

        List<DuplicateJudge.Candidate> candidates = findCandidates(report);
        if (candidates.isEmpty()) {
            return CheckOutcome.SKIPPED;
        }

        String categoryName = categoryRepository.findById(report.getCategoryId())
                .map(Category::getName).orElse(null);
        Optional<DuplicateJudge.Verdict> answer = judge.judge(report, categoryName, candidates);
        if (answer.isEmpty() || answer.get().matchId() == null) {
            log.info("Report {}: no usable duplicate verdict", reportId);
            return new CheckOutcome(true, null);
        }

        DuplicateJudge.Verdict verdict = answer.get();
        DuplicatePolicy.Decision decision = policy.decide(verdict.sameIncident(), verdict.confidence());
        log.info("Report {} vs {}: sameIncident={} confidence={} -> {}",
                reportId, verdict.matchId(), verdict.sameIncident(), verdict.confidence(), decision);

        DuplicateStatus result = switch (decision) {
            case IGNORE -> null;
            case FLAG_FOR_REVIEW -> resolution.flag(reportId, verdict.matchId(),
                    verdict.confidence(), verdict.reason());
            case ACT_AUTOMATICALLY -> resolution.applyAutomatically(reportId, verdict.matchId(),
                    autoAction, verdict.confidence(), verdict.reason());
        };
        return new CheckOutcome(true, result);
    }

    private List<DuplicateJudge.Candidate> findCandidates(Report report) {
        double dLat = GeoUtils.latitudeDelta(radiusMeters);
        double dLng = GeoUtils.longitudeDelta(radiusMeters, report.getLatitude());
        // The window is measured from the report itself, so rechecking an older report still looks at its own era.
        OffsetDateTime reference = report.getCreatedAt() != null ? report.getCreatedAt() : OffsetDateTime.now();
        OffsetDateTime since = reference.minusHours(windowHours);

        return reportRepository.findDuplicateCandidates(
                        report.getId(), report.getCategoryId(), report.getSectorId(), since,
                        report.getLatitude() - dLat, report.getLatitude() + dLat,
                        report.getLongitude() - dLng, report.getLongitude() + dLng)
                .stream()
                .filter(r -> r.getStatus() == ReportStatus.RECEIVED || r.getStatus() == ReportStatus.IN_PROGRESS)
                .map(r -> new DuplicateJudge.Candidate(r, GeoUtils.distanceMeters(
                        report.getLatitude(), report.getLongitude(), r.getLatitude(), r.getLongitude())))
                .filter(c -> c.distanceMeters() <= radiusMeters)
                .sorted(Comparator.comparingDouble(DuplicateJudge.Candidate::distanceMeters))
                .limit(MAX_CANDIDATES)
                .toList();
    }
}
