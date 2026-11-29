package com.example.Reporti.repository;

import com.example.Reporti.model.DisputeStatus;
import com.example.Reporti.model.ReportDispute;
import com.example.Reporti.model.ReportStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ReportDisputeRepository extends JpaRepository<ReportDispute, Long> {

    boolean existsByReportIdAndCitizenIdAndStatus(Long reportId, UUID citizenId, DisputeStatus status);

    List<ReportDispute> findByReportIdAndStatus(Long reportId, DisputeStatus status);

    List<ReportDispute> findByCitizenIdAndStatus(UUID citizenId, DisputeStatus status);

    /** Contestations en attente sur les signalements RESOLVED d'un secteur. */
    @Query("""
            select d from ReportDispute d
            where d.status = :status
              and d.reportId in (
                    select r.id from Report r
                    where r.sectorId = :sectorId
                      and r.status = :reportStatus
                      and r.archived = false)
            order by d.createdAt asc
            """)
    List<ReportDispute> findForSector(@Param("sectorId") Long sectorId,
                                      @Param("status") DisputeStatus status,
                                      @Param("reportStatus") ReportStatus reportStatus);
}
