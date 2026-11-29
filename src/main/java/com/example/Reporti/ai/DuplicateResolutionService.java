package com.example.Reporti.ai;

import com.example.Reporti.model.AssignmentRequest;
import com.example.Reporti.model.AssignmentRequestStatus;
import com.example.Reporti.model.DuplicateStatus;
import com.example.Reporti.model.Media;
import com.example.Reporti.model.NotificationType;
import com.example.Reporti.model.Report;
import com.example.Reporti.repository.AssignmentRequestRepository;
import com.example.Reporti.repository.MediaRepository;
import com.example.Reporti.repository.ReportRepository;
import com.example.Reporti.service.AdminUserService.ManagerInfo;
import com.example.Reporti.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Everything that changes data for the duplicate feature, each operation in one short transaction.
 *
 * Rules that keep it safe:
 *  - a duplicate is never deleted: it is archived and points to the report that stays;
 *  - the report that stays is always the OLDER one, so two reports filed at the same time can never
 *    both disappear;
 *  - every merge/removal/restore notifies the citizen who filed the affected report.
 */
@Service
public class DuplicateResolutionService {

    private static final Logger log = LoggerFactory.getLogger(DuplicateResolutionService.class);

    private final ReportRepository reportRepository;
    private final MediaRepository mediaRepository;
    private final NotificationService notificationService;
    private final AssignmentRequestRepository requestRepository;

    public DuplicateResolutionService(ReportRepository reportRepository,
                                      MediaRepository mediaRepository,
                                      NotificationService notificationService,
                                      AssignmentRequestRepository requestRepository) {
        this.reportRepository = reportRepository;
        this.mediaRepository = mediaRepository;
        this.notificationService = notificationService;
        this.requestRepository = requestRepository;
    }

    // ------------------------------------------------------------------ automatic (from the AI)

    /** Returns what was done (MERGED, REMOVED or SUSPECTED), or null when the reports changed meanwhile. */
    @Transactional
    public DuplicateStatus applyAutomatically(Long duplicateId, Long primaryId, AutoAction action,
                                              double confidence, String reason) {
        Report duplicate = loadOrNull(duplicateId);
        Report primary = loadOrNull(primaryId);
        if (!canBeFlagged(duplicate, primary)) {
            return null;
        }
        DuplicateStatus result;
        switch (action) {
            case MERGE -> {
                record(duplicate, primary, DuplicateStatus.MERGED, confidence, reason);
                mergeInto(duplicate, primary);
                result = DuplicateStatus.MERGED;
            }
            case REMOVE -> {
                record(duplicate, primary, DuplicateStatus.REMOVED, confidence, reason);
                removeAsDuplicate(duplicate, primary);
                result = DuplicateStatus.REMOVED;
            }
            default -> {
                record(duplicate, primary, DuplicateStatus.SUSPECTED, confidence, reason);
                result = DuplicateStatus.SUSPECTED;
            }
        }
        log.info("Report {} handled as duplicate of {} automatically ({})", duplicateId, primaryId, action);
        return result;
    }

    /** Returns SUSPECTED, or null when the reports changed meanwhile. */
    @Transactional
    public DuplicateStatus flag(Long duplicateId, Long primaryId, double confidence, String reason) {
        Report duplicate = loadOrNull(duplicateId);
        Report primary = loadOrNull(primaryId);
        if (!canBeFlagged(duplicate, primary)) {
            return null;
        }
        record(duplicate, primary, DuplicateStatus.SUSPECTED, confidence, reason);
        return DuplicateStatus.SUSPECTED;
    }

    // ------------------------------------------------------------------ manual (manager review)

    @Transactional
    public void merge(Long reportId, ManagerInfo manager) {
        Report duplicate = loadSuspected(reportId, manager);
        Report primary = loadPrimary(duplicate);
        duplicate.setDuplicateStatus(DuplicateStatus.MERGED);
        mergeInto(duplicate, primary);
    }

    @Transactional
    public void remove(Long reportId, ManagerInfo manager) {
        Report duplicate = loadSuspected(reportId, manager);
        Report primary = loadPrimary(duplicate);
        duplicate.setDuplicateStatus(DuplicateStatus.REMOVED);
        removeAsDuplicate(duplicate, primary);
    }

    /** "This is not a duplicate": the flag is cleared and the report carries on as normal. */
    @Transactional
    public void dismiss(Long reportId, ManagerInfo manager) {
        Report report = loadSuspected(reportId, manager);
        report.setDuplicateStatus(DuplicateStatus.DISMISSED);
        report.setDuplicateCheckedAt(OffsetDateTime.now());
        reportRepository.save(report);
    }

    /** Undo a merge or a removal: the report is visible again and gets its media back. */
    @Transactional
    public void undo(Long reportId, ManagerInfo manager) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
        requireSector(manager, report);
        if (report.getDuplicateStatus() != DuplicateStatus.MERGED
                && report.getDuplicateStatus() != DuplicateStatus.REMOVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a merged or removed report can be restored");
        }
        Long primaryId = report.getDuplicateOfReportId();

        for (Media media : mediaRepository.findByMergedFromReportId(reportId)) {
            media.setReportId(reportId);
            media.setMergedFromReportId(null);
            mediaRepository.save(media);
        }
        report.setArchived(false);
        report.setDuplicateStatus(DuplicateStatus.DISMISSED);
        report.setDuplicateCheckedAt(OffsetDateTime.now());
        reportRepository.save(report);

        notificationService.create(report.getCitizenId(), NotificationType.DUPLICATE_RESTORED,
                "Your report #" + report.getId() + " \"" + shorten(report.getTitle())
                        + "\" was restored after a review: it is handled as its own report.",
                report.getId());
        log.info("Report {} restored (was duplicate of {})", reportId, primaryId);
    }

    // ------------------------------------------------------------------ review list

    /** One row of the review screen: the flagged report next to the report it duplicates. */
    public record ReviewItem(
            Long reportId, String title, String description, Long categoryId, Long sectorId,
            OffsetDateTime createdAt, String status, Double confidence, String reason,
            Long primaryReportId, String primaryTitle, String primaryStatus, Integer distanceMeters) {
    }

    @Transactional(readOnly = true)
    public List<ReviewItem> listForReview(DuplicateStatus status, ManagerInfo manager) {
        List<Report> flagged = reportRepository.findByDuplicateStatusOrderByCreatedAtDesc(status).stream()
                .filter(r -> manager.canAccessSector(r.getSectorId()))
                .toList();
        List<Long> primaryIds = flagged.stream().map(Report::getDuplicateOfReportId)
                .filter(id -> id != null).distinct().toList();
        Map<Long, Report> primaries = reportRepository.findAllById(primaryIds).stream()
                .collect(Collectors.toMap(Report::getId, Function.identity()));

        return flagged.stream().map(r -> {
            Report p = primaries.get(r.getDuplicateOfReportId());
            Integer distance = p == null ? null : (int) Math.round(GeoUtils.distanceMeters(
                    r.getLatitude(), r.getLongitude(), p.getLatitude(), p.getLongitude()));
            return new ReviewItem(
                    r.getId(), r.getTitle(), r.getDescription(), r.getCategoryId(), r.getSectorId(),
                    r.getCreatedAt(), r.getDuplicateStatus().name(), r.getDuplicateConfidence(),
                    r.getDuplicateReason(),
                    r.getDuplicateOfReportId(), p == null ? null : p.getTitle(),
                    p == null ? null : p.getStatus().name(), distance);
        }).toList();
    }

    // ------------------------------------------------------------------ helpers

    /** A report that disappears can no longer be offered to an agent. */
    private void cancelPendingRequests(Long reportId) {
        for (AssignmentRequest request : requestRepository.findByReportIdAndStatus(reportId, AssignmentRequestStatus.PENDING)) {
            request.setStatus(AssignmentRequestStatus.CANCELLED);
            request.setRespondedAt(OffsetDateTime.now());
            requestRepository.save(request);
        }
    }

    private void mergeInto(Report duplicate, Report primary) {
        cancelPendingRequests(duplicate.getId());
        duplicate.setArchived(true);
        duplicate.setDuplicateCheckedAt(OffsetDateTime.now());
        reportRepository.save(duplicate);

        // The citizen's photos and videos are not lost: they move to the report that stays.
        for (Media media : mediaRepository.findByReportId(duplicate.getId())) {
            media.setReportId(primary.getId());
            media.setMergedFromReportId(duplicate.getId());
            mediaRepository.save(media);
        }
        notificationService.create(duplicate.getCitizenId(), NotificationType.DUPLICATE_MERGED,
                "Your report #" + duplicate.getId() + " \"" + shorten(duplicate.getTitle())
                        + "\" describes the same problem as report #" + primary.getId()
                        + ", which is already being handled. We merged them so the work is not done twice. "
                        + "Follow report #" + primary.getId() + " for updates.",
                primary.getId());
    }

    private void removeAsDuplicate(Report duplicate, Report primary) {
        cancelPendingRequests(duplicate.getId());
        duplicate.setArchived(true);
        duplicate.setDuplicateCheckedAt(OffsetDateTime.now());
        reportRepository.save(duplicate);

        notificationService.create(duplicate.getCitizenId(), NotificationType.DUPLICATE_REMOVED,
                "Your report #" + duplicate.getId() + " \"" + shorten(duplicate.getTitle())
                        + "\" was removed because it duplicates report #" + primary.getId()
                        + ", which is already being handled. Follow report #" + primary.getId()
                        + " for updates.",
                primary.getId());
    }

    private void record(Report duplicate, Report primary, DuplicateStatus status,
                        double confidence, String reason) {
        duplicate.setDuplicateOfReportId(primary.getId());
        duplicate.setDuplicateStatus(status);
        duplicate.setDuplicateConfidence(confidence);
        duplicate.setDuplicateReason(reason);
        duplicate.setDuplicateCheckedAt(OffsetDateTime.now());
        reportRepository.save(duplicate);
    }

    /** Both reports must still be open for business: neither archived, the kept one not itself a duplicate. */
    private boolean canBeFlagged(Report duplicate, Report primary) {
        return duplicate != null && primary != null
                && !duplicate.isArchived() && duplicate.getDuplicateStatus() == null
                && !primary.isArchived() && primary.getDuplicateOfReportId() == null
                && primary.getId() < duplicate.getId();
    }

    private Report loadSuspected(Long reportId, ManagerInfo manager) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
        requireSector(manager, report);
        if (report.getDuplicateStatus() != DuplicateStatus.SUSPECTED || report.getDuplicateOfReportId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This report is not waiting for a duplicate review");
        }
        return report;
    }

    private Report loadPrimary(Report duplicate) {
        Report primary = reportRepository.findById(duplicate.getDuplicateOfReportId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "The report it duplicates no longer exists"));
        if (primary.isArchived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The report it duplicates is archived, so nothing can be merged into it");
        }
        return primary;
    }

    private void requireSector(ManagerInfo manager, Report report) {
        if (!manager.canAccessSector(report.getSectorId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This report is outside your sector");
        }
    }

    private Report loadOrNull(Long id) {
        return id == null ? null : reportRepository.findById(id).orElse(null);
    }

    private static String shorten(String title) {
        if (title == null) return "";
        return title.length() > 60 ? title.substring(0, 60) + "..." : title;
    }
}
