package com.example.Reporti.dto;

import com.example.Reporti.model.AssignmentRequest;
import com.example.Reporti.model.AssignmentRequestStatus;
import com.example.Reporti.model.PriorityLevel;
import com.example.Reporti.model.Report;

import java.time.OffsetDateTime;

public record AssignmentRequestResponse(
        Long id,
        Long reportId,
        String reportTitle,
        Long categoryId,
        Long sectorId,
        PriorityLevel priority,
        String agentId,
        String agentName,
        AssignmentRequestStatus status,
        OffsetDateTime createdAt
) {
    public static AssignmentRequestResponse from(AssignmentRequest r, Report report) {
        return new AssignmentRequestResponse(
                r.getId(),
                r.getReportId(),
                report.getTitle(),
                report.getCategoryId(),
                report.getSectorId(),
                report.getPriority(),
                r.getAgentId().toString(),
                r.getAgentName(),
                r.getStatus(),
                r.getCreatedAt()
        );
    }
}
