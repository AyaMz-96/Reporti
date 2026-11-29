package com.example.Reporti.dto;

import java.time.OffsetDateTime;

public record ContactFeedbackResponse(
        Long id,
        String name,
        String email,
        String message,
        OffsetDateTime createdAt) {
}
