package com.example.Reporti.controller;

import com.example.Reporti.dto.CreateReportRequest;
import com.example.Reporti.dto.AssignmentRequestResponse;
import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.service.AdminUserService;
import com.example.Reporti.service.AssignmentRequestService;
import com.example.Reporti.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final String CITIZEN_HEADER = "X-Citizen-Id";

    private final ReportService reportService;
    private final AdminUserService userService;
    private final AssignmentRequestService requestService;

    public ReportController(ReportService reportService, AdminUserService userService,
                            AssignmentRequestService requestService) {
        this.reportService = reportService;
        this.userService = userService;
        this.requestService = requestService;
    }

    public record AssignReportRequest(String agentId) {}

    @PostMapping
    public ResponseEntity<ReportResponse> create(@Valid @RequestBody CreateReportRequest request,
                                                 @RequestHeader(CITIZEN_HEADER) Long citizenId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reportService.create(request, citizenId));
    }

    @PostMapping(value = "/{id}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<String> uploadMedia(@PathVariable Long id,
                                    @RequestHeader(CITIZEN_HEADER) Long citizenId,
                                    @RequestParam("files") List<MultipartFile> files) {
        return reportService.addMedia(id, citizenId, files);
    }

    /**
     * Sector manager only: ask an agent of the manager's sector to take a report of that sector.
     * Nothing is assigned yet: the agent receives a request and decides to accept or decline.
     */
    @PatchMapping("/{id}/assign")
    public ReportResponse assign(@PathVariable Long id,
                                 @RequestBody AssignReportRequest request,
                                 @RequestHeader(value = "Authorization", required = false) String auth) {
        AdminUserService.AgentInfo manager = userService.requireSectorManager(auth);
        if (request == null || request.agentId() == null || request.agentId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "agentId is required");
        }
        Map<String, Object> agent = userService.findAgentInSector(request.agentId().trim(), manager.sectorId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "This agent does not belong to your sector"));
        requestService.request(id, request.agentId().trim(), userService.displayNameOf(agent), manager);
        return reportService.get(id);
    }

    /** Sector manager only: the requests still waiting for an answer, for the reports of the manager's sector. */
    @GetMapping("/sector/requests")
    public List<AssignmentRequestResponse> sectorRequests(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        AdminUserService.AgentInfo manager = userService.requireSectorManager(auth);
        return requestService.listPendingForSector(manager.sectorId().longValue());
    }

    /** Sector manager only: every report of the manager's sector (sector read from Supabase, not the client). */
    @GetMapping("/sector")
    public List<ReportResponse> sectorReports(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        AdminUserService.AgentInfo manager = userService.requireSectorManager(auth);
        return reportService.listForSector(manager.sectorId().longValue());
    }

    @GetMapping
    public List<ReportResponse> list() {
        return reportService.list();
    }

    @GetMapping("/{id}")
    public ReportResponse get(@PathVariable Long id) {
        return reportService.get(id);
    }
}
