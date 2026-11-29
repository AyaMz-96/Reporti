package com.example.Reporti.ai;

import com.example.Reporti.model.DuplicateStatus;
import com.example.Reporti.service.AdminUserService;
import com.example.Reporti.service.AdminUserService.AgentInfo;
import com.example.Reporti.service.AdminUserService.ManagerInfo;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Endpoints behind the AI features. All of them are for sector managers and limited to their own sector
 * (the Supabase token is checked on every call, and the sector is read from the manager's account).
 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    public record AiStatus(boolean geminiConfigured, boolean duplicateDetectionEnabled) {
    }

    private final AdminUserService userService;
    private final AgentRecommendationService recommendations;
    private final DuplicateResolutionService duplicates;
    private final DuplicateDetectionService detection;
    private final GeminiClient gemini;

    public AiController(AdminUserService userService,
                        AgentRecommendationService recommendations,
                        DuplicateResolutionService duplicates,
                        DuplicateDetectionService detection,
                        GeminiClient gemini) {
        this.userService = userService;
        this.recommendations = recommendations;
        this.duplicates = duplicates;
        this.detection = detection;
        this.gemini = gemini;
    }

    private ManagerInfo manager(String auth) {
        AgentInfo info = userService.requireSectorManager(auth);
        return new ManagerInfo(info.id(), info.sectorId());
    }

    /** Lets the UI tell the manager when duplicate detection is switched off or has no API key. */
    @GetMapping("/status")
    public AiStatus status(@RequestHeader(value = "Authorization", required = false) String auth) {
        manager(auth);
        return new AiStatus(gemini.isConfigured(), detection.isEnabled());
    }

    /** Available agents ranked for this report, best first. */
    @GetMapping("/reports/{reportId}/agent-recommendations")
    public AgentRecommendationService.Result agentRecommendations(
            @PathVariable Long reportId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        ManagerInfo manager = manager(auth);
        return recommendations.recommend(reportId, manager);
    }

    /** Reports flagged as duplicates. status = SUSPECTED (default, needs review), MERGED, REMOVED. */
    @GetMapping("/duplicates")
    public List<DuplicateResolutionService.ReviewItem> listDuplicates(
            @RequestParam(defaultValue = "SUSPECTED") String status,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        ManagerInfo manager = manager(auth);
        DuplicateStatus parsed;
        try {
            parsed = DuplicateStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown duplicate status: " + status);
        }
        return duplicates.listForReview(parsed, manager);
    }

    /**
     * Manual "Check for duplicates now": rechecks the newest open, unassigned reports of the manager's sector
     * in the background (capped per run, with a cooldown). Poll GET /duplicates/scan for the progress.
     */
    @PostMapping("/duplicates/scan")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DuplicateDetectionService.ScanStatus startScan(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return detection.startScan(manager(auth).sectorId());
    }

    @GetMapping("/duplicates/scan")
    public DuplicateDetectionService.ScanStatus scanStatus(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return detection.scanStatus(manager(auth).sectorId());
    }

    /** Confirm a suspected duplicate: merge it into the older report. Notifies the citizen. */
    @PostMapping("/duplicates/{reportId}/merge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void merge(@PathVariable Long reportId,
                      @RequestHeader(value = "Authorization", required = false) String auth) {
        duplicates.merge(reportId, manager(auth));
    }

    /** Confirm a suspected duplicate: remove it. Notifies the citizen. */
    @PostMapping("/duplicates/{reportId}/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long reportId,
                       @RequestHeader(value = "Authorization", required = false) String auth) {
        duplicates.remove(reportId, manager(auth));
    }

    /** "Not a duplicate": clears the flag. */
    @PostMapping("/duplicates/{reportId}/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismiss(@PathVariable Long reportId,
                        @RequestHeader(value = "Authorization", required = false) String auth) {
        duplicates.dismiss(reportId, manager(auth));
    }

    /** Undo a merge or a removal. Notifies the citizen. */
    @PostMapping("/duplicates/{reportId}/undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable Long reportId,
                     @RequestHeader(value = "Authorization", required = false) String auth) {
        duplicates.undo(reportId, manager(auth));
    }
}
