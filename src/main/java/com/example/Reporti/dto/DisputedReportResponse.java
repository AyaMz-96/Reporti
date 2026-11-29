package com.example.Reporti.dto;

import com.example.Reporti.model.ReportStatus;

import java.time.OffsetDateTime;
import java.util.List;

/** Doit rester aligné avec l'interface DisputedReport de web/src/app/models.ts. */
public record DisputedReportResponse(
        Long reportId,
        String title,
        String description,
        ReportStatus status,
        Long categoryId,
        Long sectorId,
        int disputeCount,
        OffsetDateTime lastDisputedAt,
        List<String> reasons
) {}
