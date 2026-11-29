package com.example.Reporti.repository;

import com.example.Reporti.model.ReportTranslation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReportTranslationRepository extends JpaRepository<ReportTranslation, Long> {

    Optional<ReportTranslation> findByReportIdAndTargetLang(Long reportId, String targetLang);
}
