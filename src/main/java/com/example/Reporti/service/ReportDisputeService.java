package com.example.Reporti.service;

import com.example.Reporti.dto.DisputedReportResponse;
import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.model.AgentNotification;
import com.example.Reporti.model.DisputeStatus;
import com.example.Reporti.model.NotificationType;
import com.example.Reporti.model.Report;
import com.example.Reporti.model.ReportDispute;
import com.example.Reporti.model.ReportStatus;
import com.example.Reporti.repository.AgentNotificationRepository;
import com.example.Reporti.repository.MediaRepository;
import com.example.Reporti.repository.ReportDisputeRepository;
import com.example.Reporti.repository.ReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ReportDisputeService {

    private static final Logger log = LoggerFactory.getLogger(ReportDisputeService.class);
    private static final int MAX_REASON_LENGTH = 1000;

    private final ReportDisputeRepository disputeRepository;
    private final ReportRepository reportRepository;
    private final MediaRepository mediaRepository;
    private final AgentNotificationRepository agentNotifications;
    private final NotificationService citizenNotifications;
    private final WorkflowNotificationService managerNotifications;
    private final TransactionTemplate tx;

    public ReportDisputeService(ReportDisputeRepository disputeRepository,
                                ReportRepository reportRepository,
                                MediaRepository mediaRepository,
                                AgentNotificationRepository agentNotifications,
                                NotificationService citizenNotifications,
                                WorkflowNotificationService managerNotifications,
                                PlatformTransactionManager transactionManager) {
        this.disputeRepository = disputeRepository;
        this.reportRepository = reportRepository;
        this.mediaRepository = mediaRepository;
        this.agentNotifications = agentNotifications;
        this.citizenNotifications = citizenNotifications;
        this.managerNotifications = managerNotifications;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------ citoyen

    // Volontairement sans @Transactional : si une notification échoue, la contestation
    // déjà enregistrée ne doit pas être annulée (même logique que AgentStatusService).
    public void dispute(Long reportId, String citizenId, String reason) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason cannot be empty");
        }
        if (text.length() > MAX_REASON_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Reason is too long (max " + MAX_REASON_LENGTH + " characters)");
        }

        UUID citizen = UUID.fromString(citizenId);
        Report report = findReport(reportId);

        if (report.getStatus() != ReportStatus.RESOLVED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only resolved reports can be disputed");
        }
        // Le front traite ce 409 comme « déjà contesté » (report-list.ts)
        if (disputeRepository.existsByReportIdAndCitizenIdAndStatus(reportId, citizen, DisputeStatus.PENDING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You already disputed this report");
        }

        ReportDispute dispute = new ReportDispute();
        dispute.setReportId(reportId);
        dispute.setCitizenId(citizen);
        dispute.setReason(text);
        disputeRepository.save(dispute);

        managerNotifications.disputed(report);
    }

    @Transactional(readOnly = true)
    public List<Long> myDisputedReportIds(String citizenId) {
        return disputeRepository.findByCitizenIdAndStatus(UUID.fromString(citizenId), DisputeStatus.PENDING)
                .stream().map(ReportDispute::getReportId).distinct().toList();
    }

    // ------------------------------------------------------------ sector manager

    @Transactional(readOnly = true)
    public List<DisputedReportResponse> pendingForSector(Integer sectorId) {
        List<ReportDispute> disputes = disputeRepository.findForSector(
                sectorId.longValue(), DisputeStatus.PENDING, ReportStatus.RESOLVED);
        if (disputes.isEmpty()) return List.of();

        Map<Long, List<ReportDispute>> byReport = disputes.stream()
                .collect(Collectors.groupingBy(ReportDispute::getReportId,
                        LinkedHashMap::new, Collectors.toList()));
        Map<Long, Report> reports = reportRepository.findAllById(byReport.keySet()).stream()
                .collect(Collectors.toMap(Report::getId, r -> r));

        return byReport.entrySet().stream()
                .filter(e -> reports.containsKey(e.getKey()))
                .map(e -> {
                    Report r = reports.get(e.getKey());
                    List<ReportDispute> list = e.getValue();
                    OffsetDateTime last = list.stream().map(ReportDispute::getCreatedAt)
                            .max(Comparator.naturalOrder()).orElse(null);
                    return new DisputedReportResponse(
                            r.getId(), r.getTitle(), r.getDescription(), r.getStatus(),
                            r.getCategoryId(), r.getSectorId(),
                            (int) list.stream().map(ReportDispute::getCitizenId).distinct().count(),
                            last,
                            list.stream().map(ReportDispute::getReason).toList());
                })
                .sorted(Comparator.comparing(DisputedReportResponse::lastDisputedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /** Le manager accepte les contestations : le report repasse IN_PROGRESS. */
    public ReportResponse reopen(Long reportId, String managerId, Integer sectorId) {
        Decision decision = tx.execute(status -> {
            Report report = loadContestedReport(reportId, sectorId);
            List<ReportDispute> pending = pendingOf(reportId);

            report.setStatus(ReportStatus.IN_PROGRESS);
            reportRepository.save(report);
            decide(pending, DisputeStatus.ACCEPTED, managerId);
            return new Decision(report, pending);
        });

        Report report = decision.report();
        try {
            for (UUID citizen : citizensOf(decision.disputes())) {
                citizenNotifications.create(citizen, NotificationType.STATUS_CHANGED,
                        "Your dispute was accepted: report \"" + report.getTitle() + "\" has been reopened",
                        report.getId());
            }
            if (report.getAgentId() != null) {
                notifyAgentUser(report.getAgentId(), NotificationType.DISPUTE,
                        "Report #" + report.getId() + " \"" + report.getTitle()
                                + "\" was reopened after a citizen dispute", report.getId());
            }
        } catch (RuntimeException e) {
            log.warn("Could not send reopen notifications for report {}: {}", reportId, e.getMessage());
        }
        return ReportResponse.from(report, mediaRepository.findByReportId(reportId));
    }

    /** Le manager refuse les contestations : le report reste RESOLVED. */
    public void reject(Long reportId, String managerId, Integer sectorId) {
        Decision decision = tx.execute(status -> {
            Report report = loadContestedReport(reportId, sectorId);
            List<ReportDispute> pending = pendingOf(reportId);
            decide(pending, DisputeStatus.REJECTED, managerId);
            return new Decision(report, pending);
        });

        try {
            for (UUID citizen : citizensOf(decision.disputes())) {
                citizenNotifications.create(citizen, NotificationType.DISPUTE,
                        "Your dispute on report \"" + decision.report().getTitle()
                                + "\" was rejected: the report stays resolved",
                        reportId);
            }
        } catch (RuntimeException e) {
            log.warn("Could not send reject notifications for report {}: {}", reportId, e.getMessage());
        }
    }

    // ------------------------------------------------------------------ interne

    private record Decision(Report report, List<ReportDispute> disputes) {}

    private Report loadContestedReport(Long reportId, Integer sectorId) {
        Report report = findReport(reportId);
        if (!report.getSectorId().equals(sectorId.longValue())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This report is outside your sector");
        }
        if (report.getStatus() != ReportStatus.RESOLVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This report is not resolved");
        }
        return report;
    }

    private List<ReportDispute> pendingOf(Long reportId) {
        List<ReportDispute> pending = disputeRepository.findByReportIdAndStatus(reportId, DisputeStatus.PENDING);
        if (pending.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No pending dispute for this report");
        }
        return pending;
    }

    private void decide(List<ReportDispute> disputes, DisputeStatus outcome, String managerId) {
        OffsetDateTime now = OffsetDateTime.now();
        UUID manager = UUID.fromString(managerId);
        for (ReportDispute d : disputes) {
            d.setStatus(outcome);
            d.setDecidedAt(now);
            d.setDecidedBy(manager);
        }
        disputeRepository.saveAll(disputes);
    }

    private List<UUID> citizensOf(List<ReportDispute> disputes) {
        return disputes.stream().map(ReportDispute::getCitizenId).distinct().toList();
    }

    /** Les agents et sector managers lisent leurs notifications dans agent_notifications. */
    private void notifyAgentUser(UUID userId, NotificationType type, String message, Long reportId) {
        AgentNotification n = new AgentNotification();
        n.setAgentId(userId);
        n.setReportId(reportId);
        n.setType(type);
        n.setMessage(message);
        agentNotifications.save(n);
    }

    private Report findReport(Long reportId) {
        return reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
    }
}
