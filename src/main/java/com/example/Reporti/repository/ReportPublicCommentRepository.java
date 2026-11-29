package com.example.Reporti.repository;

import com.example.Reporti.model.ReportPublicComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReportPublicCommentRepository extends JpaRepository<ReportPublicComment, Long> {

    List<ReportPublicComment> findByReportIdOrderByCreatedAtAsc(Long reportId);
}
