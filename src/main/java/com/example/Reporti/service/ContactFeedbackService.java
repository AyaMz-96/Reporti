package com.example.Reporti.service;

import com.example.Reporti.dto.ContactFeedbackResponse;
import com.example.Reporti.dto.SubmitFeedbackRequest;
import com.example.Reporti.model.ContactFeedback;
import com.example.Reporti.repository.ContactFeedbackRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ContactFeedbackService {

    private final ContactFeedbackRepository repository;
    private final AdminUserService adminUserService;

    public ContactFeedbackService(
            ContactFeedbackRepository repository,
            AdminUserService adminUserService) {
        this.repository = repository;
        this.adminUserService = adminUserService;
    }

    public ContactFeedbackResponse submit(SubmitFeedbackRequest request) {
        ContactFeedback feedback = new ContactFeedback();
        feedback.setName(request.name() == null || request.name().isBlank() ? null : request.name().trim());
        feedback.setEmail(request.email() == null || request.email().isBlank() ? null : request.email().trim());
        feedback.setMessage(request.message().trim());
        return toResponse(repository.save(feedback));
    }

    public List<ContactFeedbackResponse> listForAdmin(String authorization) {
        adminUserService.requireAdmin(authorization);
        return repository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toResponse)
                .toList();
    }

    private ContactFeedbackResponse toResponse(ContactFeedback feedback) {
        return new ContactFeedbackResponse(
                feedback.getId(),
                feedback.getName(),
                feedback.getEmail(),
                feedback.getMessage(),
                feedback.getCreatedAt());
    }
}
