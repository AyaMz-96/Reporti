package com.example.Reporti.ai;

import com.example.Reporti.model.Report;
import com.example.Reporti.model.ReportStatus;
import com.example.Reporti.repository.ReportRepository;
import com.example.Reporti.service.AdminUserService;
import com.example.Reporti.service.AdminUserService.AgentInfo;
import com.example.Reporti.service.AdminUserService.ManagerInfo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Suggests the best-fitting available agents for a report (see {@link AgentScorer} for the rules).
 * Only agents of the sector manager's own sector are considered, like the manual assignment.
 */
@Service
public class AgentRecommendationService {

    public record Result(Long reportId, String bestAgentId, List<AgentScorer.Recommendation> recommendations) {
    }

    private final AdminUserService userService;
    private final ReportRepository reportRepository;

    public AgentRecommendationService(AdminUserService userService, ReportRepository reportRepository) {
        this.userService = userService;
        this.reportRepository = reportRepository;
    }

    // No @Transactional here on purpose: the call to Supabase must not hold a database connection.
    public Result recommend(Long reportId, ManagerInfo manager) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
        if (!manager.canAccessSector(report.getSectorId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This report is outside your sector");
        }

        List<AgentInfo> agents = userService.listAvailableAgentInfos(manager.sectorId());
        Map<String, Integer> openTasks = countOpenTasks(agents);

        List<AgentScorer.AgentProfile> profiles = agents.stream()
                .map(a -> new AgentScorer.AgentProfile(a.id(), a.fullName(), a.email(),
                        a.categoryIds(), a.sectorId(), openTasks.getOrDefault(a.id(), 0)))
                .toList();

        List<AgentScorer.Recommendation> ranked =
                AgentScorer.rank(report.getCategoryId(), report.getSectorId(), profiles);
        String best = ranked.stream().filter(AgentScorer.Recommendation::best)
                .map(AgentScorer.Recommendation::agentId).findFirst().orElse(null);
        return new Result(reportId, best, ranked);
    }

    /** Number of IN_PROGRESS reports per agent. */
    private Map<String, Integer> countOpenTasks(List<AgentInfo> agents) {
        List<UUID> ids = agents.stream().map(a -> parseUuid(a.id())).filter(id -> id != null).toList();
        Map<String, Integer> counts = new HashMap<>();
        if (ids.isEmpty()) {
            return counts;
        }
        for (Report r : reportRepository.findByAgentIdInAndArchivedFalse(ids)) {
            if (r.getStatus() == ReportStatus.IN_PROGRESS && r.getAgentId() != null) {
                counts.merge(r.getAgentId().toString(), 1, Integer::sum);
            }
        }
        return counts;
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }
}
