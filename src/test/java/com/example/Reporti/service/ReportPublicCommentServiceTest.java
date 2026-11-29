package com.example.Reporti.service;

import com.example.Reporti.model.ReportPublicComment;
import com.example.Reporti.repository.ReportPublicCommentRepository;
import com.example.Reporti.repository.ReportRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportPublicCommentServiceTest {

    @Mock
    private ReportPublicCommentRepository commentRepository;

    @Mock
    private ReportRepository reportRepository;

    @InjectMocks
    private ReportPublicCommentService service;

    @Test
    void addTrimsCommentAndStoresAuthenticatedAuthor() {
        UUID authorId = UUID.randomUUID();
        when(reportRepository.existsById(12L)).thenReturn(true);
        when(commentRepository.save(any(ReportPublicComment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.add(12L, authorId.toString(), "Taylor", "  Thanks for reporting this.  ", null);

        ArgumentCaptor<ReportPublicComment> captor = ArgumentCaptor.forClass(ReportPublicComment.class);
        verify(commentRepository).save(captor.capture());
        assertEquals(12L, captor.getValue().getReportId());
        assertEquals(authorId, captor.getValue().getAuthorId());
        assertEquals("Taylor", captor.getValue().getAuthorName());
        assertEquals("Thanks for reporting this.", captor.getValue().getContent());
    }

    @Test
    void addRejectsBlankCommentWithoutSaving() {
        when(reportRepository.existsById(12L)).thenReturn(true);

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.add(12L, UUID.randomUUID().toString(), "Taylor", "  ", null));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(commentRepository, never()).save(any(ReportPublicComment.class));
    }
}
