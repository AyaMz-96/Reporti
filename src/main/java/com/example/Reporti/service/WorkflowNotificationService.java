package com.example.Reporti.service;

import com.example.Reporti.model.AgentNotification;
import com.example.Reporti.model.NotificationType;
import com.example.Reporti.model.Report;
import com.example.Reporti.repository.AgentNotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Notifications vers les sector managers et les agents (table agent_notifications).
 * Ne lève jamais d'exception : une notification ratée ne doit pas faire échouer
 * l'action principale.
 */
@Service
public class WorkflowNotificationService {

    private static final Logger log = LoggerFactory.getLogger(WorkflowNotificationService.class);

    private final AdminUserService userService;
    private final AgentNotificationRepository notifications;

    public WorkflowNotificationService(AdminUserService userService,
                                       AgentNotificationRepository notifications) {
        this.userService = userService;
        this.notifications = notifications;
    }

    /** Un citoyen vient de créer un report : managers du secteur + agents correspondants. */
    public void newReport(Long reportId, String title, Long categoryId, Long sectorId) {
        notifyManagers(sectorId, reportId, NotificationType.NEW_REPORT,
                "New report in your sector: \"" + title + "\"");
        notifyMatchingAgents(categoryId, sectorId, reportId, NotificationType.NEW_REPORT,
                "New report available: #" + reportId + " \"" + title + "\"", null);
    }

    /** L'agent a résolu le report : managers du secteur. */
    public void resolved(Report report) {
        notifyManagers(report.getSectorId(), report.getId(), NotificationType.STATUS_CHANGED,
                "Report #" + report.getId() + " \"" + report.getTitle() + "\" was resolved by the agent");
    }

    /** Un citoyen conteste la résolution : managers du secteur. */
    public void disputed(Report report) {
        notifyManagers(report.getSectorId(), report.getId(), NotificationType.DISPUTE,
                "A citizen disputed the resolution of report #" + report.getId()
                        + " \"" + report.getTitle() + "\"");
    }

    /** Agents disponibles dont la catégorie et le secteur correspondent au report. */
    public void notifyMatchingAgents(Long categoryId, Long sectorId, Long reportId,
                                     NotificationType type, String message, UUID excludedAgent) {
        try {
            Integer cat = categoryId == null ? null : categoryId.intValue();
            Integer sec = sectorId == null ? null : sectorId.intValue();
            for (Map<String, Object> agent : userService.getAvailableAgents(cat, sec)) {
                UUID agentId = UUID.fromString(String.valueOf(agent.get("id")));
                if (agentId.equals(excludedAgent)) continue;
                save(agentId, reportId, type, message);
            }
        } catch (RuntimeException e) {
            log.warn("Could not notify agents ({}) for report {}: {}", type, reportId, e.getMessage());
        }
    }

    private void notifyManagers(Long sectorId, Long reportId, NotificationType type, String message) {
        try {
            List<String> managerIds = userService.findSectorManagerIds(sectorId);
            for (String managerId : managerIds) {
                save(UUID.fromString(managerId), reportId, type, message);
            }
        } catch (RuntimeException e) {
            log.warn("Could not notify sector managers ({}) for report {}: {}",
                    type, reportId, e.getMessage());
        }
    }

    private void save(UUID userId, Long reportId, NotificationType type, String message) {
        AgentNotification n = new AgentNotification();
        n.setAgentId(userId);
        n.setReportId(reportId);
        n.setType(type);
        n.setMessage(message);
        notifications.save(n);
    }
}
