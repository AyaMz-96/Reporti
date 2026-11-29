package com.example.Reporti.controller;

import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.service.DisputeService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports/{reportId}/dispute")
public class DisputeController {

    public record DisputeRequest(String reason) {}

    private final DisputeService service;

    public DisputeController(DisputeService service) {
        this.service = service;
    }

    @PostMapping
    public ReportResponse dispute(@PathVariable Long reportId,
                                  @RequestHeader("X-Citizen-Id") Long citizenId,
                                  @RequestBody DisputeRequest request) {
        return service.dispute(reportId, citizenId, request.reason());
    }
}