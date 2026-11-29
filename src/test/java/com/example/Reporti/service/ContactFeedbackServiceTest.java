package com.example.Reporti.service;

import com.example.Reporti.dto.SubmitFeedbackRequest;
import com.example.Reporti.model.ContactFeedback;
import com.example.Reporti.repository.ContactFeedbackRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class ContactFeedbackServiceTest {

    @Mock
    private ContactFeedbackRepository repository;

    @Mock
    private AdminUserService adminUserService;

    @InjectMocks
    private ContactFeedbackService service;

    @Test
    void submitTrimsContentAndStoresBlankContactDetailsAsNull() {
        when(repository.save(any(ContactFeedback.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.submit(new SubmitFeedbackRequest("  ", "  ", "  Please improve the map.  "));

        ArgumentCaptor<ContactFeedback> captor = ArgumentCaptor.forClass(ContactFeedback.class);
        verify(repository).save(captor.capture());
        assertNull(captor.getValue().getName());
        assertNull(captor.getValue().getEmail());
        assertEquals("Please improve the map.", captor.getValue().getMessage());
    }

    @Test
    void adminListChecksAuthorizationBeforeQueryingFeedback() {
        doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN))
                .when(adminUserService).requireAdmin(null);

        assertThrows(ResponseStatusException.class, () -> service.listForAdmin(null));

        verify(repository, never()).findAllByOrderByCreatedAtDesc();
    }
}
