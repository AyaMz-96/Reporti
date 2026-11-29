package com.example.Reporti.service;

import com.example.Reporti.dto.AssignmentRequestResponse;
import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.model.AssignmentRequest;
import com.example.Reporti.model.AssignmentRequestStatus;
import com.example.Reporti.model.NotificationType;
import com.example.Reporti.model.Report;
import com.example.Reporti.model.ReportStatus;
import com.example.Reporti.repository.AssignmentRequestRepository;
import com.example.Reporti.repository.MediaRepository;
import com.example.Reporti.repository.ReportRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * A sector manager never assigns a report directly: they send a request to an agent,
 * who then accepts (the report becomes theirs, IN_PROGRESS) or declines.
 */
@Service
public class AssignmentRequestService {

    private final AssignmentRequestRepository requestRepository;
    private final ReportRepository reportRepository;
    private final MediaRepository mediaRepository;
    private final AgentNotificationService notificationService;

    public AssignmentRequestService(AssignmentRequestRepository requestRepository,
                                    ReportRepository reportRepository,
                                    MediaRepository mediaRepository,
                                    AgentNotificationService notificationService) {
        this.requestRepository = requestRepository;
        this.reportRepository = reportRepository;
        this.mediaRepository = mediaRepository;
        this.notificationService = notificationService;
    }

    // ----- sector manager side -----

    @Transactional
    public void request(Long reportId, String agentId, String agentName, AdminUserService.AgentInfo manager) {
        Report report = findReport(reportId);
        if (manager.sectorId() == null || !report.getSectorId().equals(manager.sectorId().longValue())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This report is outside your sector");
        }
        if (report.getStatus() != ReportStatus.RECEIVED || report.getAgentId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This report is no longer awaiting assignment");
        }
        UUID agentUuid = parseUuid(agentId, "agentId");

        // Sending a new request replaces the previous open one (e.g. the agent never answered)
        for (AssignmentRequest old : requestRepository.findByReportIdAndStatus(reportId, AssignmentRequestStatus.PENDING)) {
            old.setStatus(AssignmentRequestStatus.CANCELLED);
            old.setRespondedAt(OffsetDateTime.now());
        }
        requestRepository.flush();

        AssignmentRequest request = new AssignmentRequest();
        request.setReportId(reportId);
        request.setAgentId(agentUuid);
        request.setAgentName(agentName);
        request.setRequestedBy(parseUuid(manager.id(), "manager"));
        requestRepository.save(request);

        notificationService.notify(agentUuid, reportId, NotificationType.ASSIGNED,
                "Your sector manager asks you to take report #" + report.getId() + " \"" + report.getTitle()
                        + "\". Open Assignments to accept or decline.");
    }

    @Transactional(readOnly = true)
    public List<AssignmentRequestResponse> listPendingForSector(Long sectorId) {
        Set<Long> reportIds = reportRepository.findByArchivedFalseOrderByCreatedAtDesc().stream()
                .filter(r -> sectorId.equals(r.getSectorId()))
                .map(Report::getId)
                .collect(Collectors.toSet());
        if (reportIds.isEmpty()) return List.of();
        return requestRepository.findByReportIdInAndStatus(reportIds, AssignmentRequestStatus.PENDING).stream()
                .map(r -> AssignmentRequestResponse.from(r, findReport(r.getReportId())))
                .toList();
    }

    // ----- agent side -----

    @Transactional(readOnly = true)
    public List<AssignmentRequestResponse> listPendingForAgent(String agentId) {
        return requestRepository
                .findByAgentIdAndStatusOrderByCreatedAtDesc(UUID.fromString(agentId), AssignmentRequestStatus.PENDING)
                .stream()
                .map(r -> new Object[] { r, findReport(r.getReportId()) })
                .filter(pair -> {
                    Report report = (Report) pair[1];
                    return report.getStatus() == ReportStatus.RECEIVED && report.getAgentId() == null;
                })
                .map(pair -> AssignmentRequestResponse.from((AssignmentRequest) pair[0], (Report) pair[1]))
                .toList();
    }

    @Transactional
    public ReportResponse accept(Long requestId, AdminUserService.AgentInfo agent) {
        AssignmentRequest request = ownPendingRequest(requestId, agent.id());
        Report report = findReport(request.getReportId());
        if (report.getStatus() != ReportStatus.RECEIVED || report.getAgentId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This report is no longer available");
        }
        report.setAgentId(request.getAgentId());
        report.setStatus(ReportStatus.IN_PROGRESS);
        reportRepository.save(report);

        request.setStatus(AssignmentRequestStatus.ACCEPTED);
        request.setRespondedAt(OffsetDateTime.now());

        notificationService.notify(request.getRequestedBy(), report.getId(), NotificationType.STATUS_CHANGED,
                displayName(agent) + " accepted report #" + report.getId() + " \"" + report.getTitle()
                        + "\". It is now in progress.");
        return ReportResponse.from(report, mediaRepository.findByReportId(report.getId()));
    }

    @Transactional
    public void decline(Long requestId, AdminUserService.AgentInfo agent) {
        AssignmentRequest request = ownPendingRequest(requestId, agent.id());
        request.setStatus(AssignmentRequestStatus.DECLINED);
        request.setRespondedAt(OffsetDateTime.now());

        Report report = findReport(request.getReportId());
        notificationService.notify(request.getRequestedBy(), report.getId(), NotificationType.AGENT_REFUSAL,
                displayName(agent) + " declined report #" + report.getId() + " \"" + report.getTitle()
                        + "\". You can send it to another agent.");
    }

    // ----- helpers -----

    private AssignmentRequest ownPendingRequest(Long requestId, String agentId) {
        AssignmentRequest request = requestRepository.findByIdAndAgentId(requestId, UUID.fromString(agentId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
        if (request.getStatus() != AssignmentRequestStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is no longer pending");
        }
        return request;
    }

    private String displayName(AdminUserService.AgentInfo agent) {
        return agent.fullName() != null && !agent.fullName().isBlank() ? agent.fullName() : agent.email();
    }

    private Report findReport(Long reportId) {
        return reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
    }

    private UUID parseUuid(String value, String field) {
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be a valid UUID");
        }
    }
}
