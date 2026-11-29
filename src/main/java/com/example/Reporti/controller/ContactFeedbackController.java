package com.example.Reporti.controller;

import com.example.Reporti.dto.ContactFeedbackResponse;
import com.example.Reporti.dto.SubmitFeedbackRequest;
import com.example.Reporti.service.ContactFeedbackService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/feedback")
public class ContactFeedbackController {

    private final ContactFeedbackService service;

    public ContactFeedbackController(ContactFeedbackService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ContactFeedbackResponse> submit(@Valid @RequestBody SubmitFeedbackRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.submit(request));
    }
}
