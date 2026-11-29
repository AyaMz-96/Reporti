package com.example.Reporti.service;

import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.model.AgentNotification;
import com.example.Reporti.model.NotificationType;
import com.example.Reporti.model.Report;
import com.example.Reporti.model.ReportStatus;
import com.example.Reporti.repository.AgentNotificationRepository;
import com.example.Reporti.repository.MediaRepository;
import com.example.Reporti.repository.ReportRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class DisputeService {

    private static final int MAX_LENGTH = 1000;

    private final ReportRepository reportRepository;
    private final MediaRepository mediaRepository;
    private final AgentNotificationRepository agentNotifications;

    public DisputeService(ReportRepository reportRepository,
                          MediaRepository mediaRepository,
                          AgentNotificationRepository agentNotifications) {
        this.reportRepository = reportRepository;
        this.mediaRepository = mediaRepository;
        this.agentNotifications = agentNotifications;
    }

    @Transactional
    public ReportResponse dispute(Long reportId, Long citizenId, String reason) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));

        if (!report.getCitizenId().equals(citizenId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This report belongs to another citizen");
        }
        if (report.getStatus() != ReportStatus.RESOLVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a resolved report can be disputed");
        }

        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A justification is required");
        }
        if (text.length() > MAX_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Justification is too long (max " + MAX_LENGTH + " characters)");
        }

        // On garde l'ancien agent pour le notifier avant de le retirer
        UUID previousAgent = report.getAgentId();

        // Retour à l'admin : statut RECEIVED + plus d'agent, l'admin réassigne
        report.setStatus(ReportStatus.RECEIVED);
        report.setAgentId(null);
        Report saved = reportRepository.save(report);

        if (previousAgent != null) {
            AgentNotification n = new AgentNotification();
            n.setAgentId(previousAgent);
            n.setReportId(saved.getId());
            n.setType(NotificationType.DISPUTE);
            n.setMessage("The resolution of report #" + saved.getId() + " \"" + saved.getTitle()
                    + "\" was disputed: " + text
                    + ". The report was returned to the admin for reassignment.");
            agentNotifications.save(n);
        }
        return ReportResponse.from(saved, mediaRepository.findByReportId(reportId));
    }
}