package com.example.Reporti.controller;

import com.example.Reporti.dto.DisputedReportResponse;
import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.service.AdminUserService;
import com.example.Reporti.service.ReportDisputeService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Appelé par web/src/app/dispute-api.ts. */
@RestController
@RequestMapping("/api")
public class DisputeController {

    public record DisputeRequest(String reason) {}

    private final AdminUserService userService;
    private final ReportDisputeService disputeService;

    public DisputeController(AdminUserService userService, ReportDisputeService disputeService) {
        this.userService = userService;
        this.disputeService = disputeService;
    }

    // ---------- Citoyen ----------

    @PostMapping("/reports/{reportId}/disputes")
    @ResponseStatus(HttpStatus.CREATED)
    public void dispute(@PathVariable Long reportId,
                        @RequestBody DisputeRequest request,
                        @RequestHeader(value = "Authorization", required = false) String auth) {
        String citizenId = userService.resolveUserFromToken(auth).id();
        disputeService.dispute(reportId, citizenId, request.reason());
    }

    @GetMapping("/reports/disputes/mine")
    public List<Long> mine(@RequestHeader(value = "Authorization", required = false) String auth) {
        return disputeService.myDisputedReportIds(userService.resolveUserFromToken(auth).id());
    }

    // ---------- Sector manager ----------

    @GetMapping("/manager/disputes")
    public List<DisputedReportResponse> pending(@RequestHeader(value = "Authorization", required = false) String auth) {
        return disputeService.pendingForSector(requireManager(auth).sectorId());
    }

    @PostMapping("/manager/disputes/{reportId}/reopen")
    public ReportResponse reopen(@PathVariable Long reportId,
                                 @RequestHeader(value = "Authorization", required = false) String auth) {
        AdminUserService.AgentInfo manager = requireManager(auth);
        return disputeService.reopen(reportId, manager.id(), manager.sectorId());
    }

    @PostMapping("/manager/disputes/{reportId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@PathVariable Long reportId,
                       @RequestHeader(value = "Authorization", required = false) String auth) {
        AdminUserService.AgentInfo manager = requireManager(auth);
        disputeService.reject(reportId, manager.id(), manager.sectorId());
    }

    private AdminUserService.AgentInfo requireManager(String auth) {
        AdminUserService.AgentInfo user = userService.resolveAgentFromToken(auth);
        if (!"sector_manager".equals(user.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sector managers only");
        }
        if (user.sectorId() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No sector is assigned to your account");
        }
        return user;
    }
}
