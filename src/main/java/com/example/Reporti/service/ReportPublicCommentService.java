package com.example.Reporti.service;

import com.example.Reporti.model.ReportPublicComment;
import com.example.Reporti.repository.ReportPublicCommentRepository;
import com.example.Reporti.repository.ReportRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ReportPublicCommentService {

    private static final int MAX_LENGTH = 2000;

    private final ReportPublicCommentRepository commentRepository;
    private final ReportRepository reportRepository;

    public ReportPublicCommentService(ReportPublicCommentRepository commentRepository,
                                      ReportRepository reportRepository) {
        this.commentRepository = commentRepository;
        this.reportRepository = reportRepository;
    }

    @Transactional(readOnly = true)
    public List<ReportPublicComment> list(Long reportId) {
        requireReport(reportId);
        return commentRepository.findByReportIdOrderByCreatedAtAsc(reportId);
    }

    @Transactional
    public ReportPublicComment add(Long reportId, String authorId, String authorName, String content, Long parentCommentId) {
        requireReport(reportId);

        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Comment cannot be empty");
        }
        if (text.length() > MAX_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Comment is too long (max " + MAX_LENGTH + " characters)");
        }

        ReportPublicComment comment = new ReportPublicComment();
        comment.setReportId(reportId);
        if (authorId != null) {
            try {
                comment.setAuthorId(UUID.fromString(authorId));
            } catch (Exception ignored) {}
        }
        comment.setAuthorName(authorName == null || authorName.isBlank() ? "Citizen" : authorName);
        comment.setContent(text);
        comment.setParentCommentId(parentCommentId);
        return commentRepository.save(comment);
    }

    private void requireReport(Long reportId) {
        if (!reportRepository.existsById(reportId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found");
        }
    }
}
