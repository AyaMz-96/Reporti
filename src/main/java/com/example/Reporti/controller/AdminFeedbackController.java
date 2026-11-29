package com.example.Reporti.controller;

import com.example.Reporti.dto.ContactFeedbackResponse;
import com.example.Reporti.service.ContactFeedbackService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/feedback")
public class AdminFeedbackController {

    private final ContactFeedbackService service;

    public AdminFeedbackController(ContactFeedbackService service) {
        this.service = service;
    }

    @GetMapping
    public List<ContactFeedbackResponse> list(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return service.listForAdmin(authorization);
    }
}
