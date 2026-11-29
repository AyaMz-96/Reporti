package com.example.Reporti.repository;

import com.example.Reporti.model.DuplicateStatus;
import com.example.Reporti.model.Report;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, Long> {

    List<Report> findByArchivedFalseOrderByCreatedAtDesc();

    /**
     * Older reports of the same category, inside a bounding box and recent enough, that could be
     * the same incident as {@code reportId}. Only reports that are not already duplicates themselves.
     * The exact distance and the status are checked afterwards in Java.
     */
    @Query("""
            select r from Report r
            where r.archived = false
              and r.id < :reportId
              and r.duplicateOfReportId is null
              and r.categoryId = :categoryId
              and r.sectorId = :sectorId
              and r.createdAt >= :since
              and r.latitude between :minLat and :maxLat
              and r.longitude between :minLng and :maxLng
            order by r.createdAt desc
            """)
    List<Report> findDuplicateCandidates(@Param("reportId") Long reportId,
                                         @Param("categoryId") Long categoryId,
                                         @Param("sectorId") Long sectorId,
                                         @Param("since") OffsetDateTime since,
                                         @Param("minLat") double minLat,
                                         @Param("maxLat") double maxLat,
                                         @Param("minLng") double minLng,
                                         @Param("maxLng") double maxLng);

    /** Reports flagged with the given duplicate status (review list), newest first. */
    List<Report> findByDuplicateStatusOrderByCreatedAtDesc(DuplicateStatus status);

    /** Reports currently assigned to any of these agents (used to count their workload). */
    List<Report> findByAgentIdInAndArchivedFalse(Collection<UUID> agentIds);
}