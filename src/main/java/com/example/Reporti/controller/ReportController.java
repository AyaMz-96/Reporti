package com.example.Reporti.controller;

import com.example.Reporti.dto.CreateReportRequest;
import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.service.AdminUserService; // NEW
import com.example.Reporti.service.ReportService;
import com.example.Reporti.service.WorkflowNotificationService; // NEW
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

import java.util.List;
import java.util.UUID; // NEW

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final String CITIZEN_HEADER = "X-Citizen-Id";

    private final ReportService reportService;
    private final AdminUserService userService; // NEW
    private final WorkflowNotificationService managerNotifications; // NEW

    // CHANGED : AdminUserService injecté pour lire le token du citoyen
    public ReportController(ReportService reportService, AdminUserService userService,
                            WorkflowNotificationService managerNotifications) {
        this.reportService = reportService;
        this.userService = userService;
        this.managerNotifications = managerNotifications;
    }

    public record AssignReportRequest(String agentId) {}

    @PostMapping
    public ResponseEntity<ReportResponse> create(@Valid @RequestBody CreateReportRequest request,
                                                 @RequestHeader(CITIZEN_HEADER) Long citizenId,
                                                 @RequestHeader(value = "Authorization", required = false) String authorization) { // NEW

        UUID citizenUuid = resolveCitizenUuid(authorization); // NEW

        ReportResponse created = reportService.create(request, citizenId, citizenUuid);
        managerNotifications.newReport(created.id(), created.title(), created.categoryId(), created.sectorId()); // NEW
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping(value = "/{id}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<String> uploadMedia(@PathVariable Long id,
                                    @RequestHeader(CITIZEN_HEADER) Long citizenId,
                                    @RequestParam("files") List<MultipartFile> files) {
        return reportService.addMedia(id, citizenId, files);
    }

    @PatchMapping("/{id}/assign")
    public ReportResponse assign(@PathVariable Long id, @RequestBody AssignReportRequest request) {
        return reportService.assignReport(id, request.agentId());
    }

    @GetMapping
    public List<ReportResponse> list() {
        return reportService.list();
    }

    @GetMapping("/{id}")
    public ReportResponse get(@PathVariable Long id) {
        return reportService.get(id);
    }

    /**
     * NEW : UUID Supabase du citoyen connecté, lu dans le token.
     * Sans token (ou token invalide) on renvoie null : la création du signalement
     * continue de fonctionner comme avant, seulement sans notifications pour son auteur.
     */
    private UUID resolveCitizenUuid(String authorization) {
        if (authorization == null || authorization.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(userService.resolveUserFromToken(authorization).id());
        } catch (RuntimeException e) {
            return null;
        }
    }
}