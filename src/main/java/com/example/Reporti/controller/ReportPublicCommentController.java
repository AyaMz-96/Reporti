package com.example.Reporti.controller;

import com.example.Reporti.model.ReportPublicComment;
import com.example.Reporti.service.AdminUserService;
import com.example.Reporti.service.ReportPublicCommentService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/reports/{reportId}/comments")
public class ReportPublicCommentController {

    public record CommentRequest(String content, Long parentCommentId) {}

    public record CommentResponse(Long id, Long reportId, String authorId,
                                  String authorName, String content, Long parentCommentId,
                                  OffsetDateTime createdAt) {
        static CommentResponse from(ReportPublicComment comment) {
            return new CommentResponse(
                    comment.getId(),
                    comment.getReportId(),
                    comment.getAuthorId() == null ? null : comment.getAuthorId().toString(),
                    comment.getAuthorName(),
                    comment.getContent(),
                    comment.getParentCommentId(),
                    comment.getCreatedAt()
            );
        }
    }

    private final AdminUserService userService;
    private final ReportPublicCommentService commentService;

    public ReportPublicCommentController(AdminUserService userService,
                                         ReportPublicCommentService commentService) {
        this.userService = userService;
        this.commentService = commentService;
    }

    @GetMapping
    public List<CommentResponse> list(@PathVariable Long reportId) {
        return commentService.list(reportId).stream().map(CommentResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse add(@PathVariable Long reportId,
                               @RequestBody CommentRequest request,
                               @RequestHeader(value = "Authorization", required = false) String authorization) {
        AdminUserService.AuthenticatedUser user = null;
        try {
            user = userService.resolveUserFromToken(authorization);
        } catch (Exception ignored) {}

        String authorId = user != null ? user.id() : null;
        String authorName = user != null ? user.fullName() : "Citizen";
        return CommentResponse.from(commentService.add(
                reportId, authorId, authorName, request.content(), request.parentCommentId()));
    }
}
