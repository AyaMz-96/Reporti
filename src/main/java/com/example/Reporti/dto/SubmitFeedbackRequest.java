package com.example.Reporti.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SubmitFeedbackRequest(
        @Size(max = 120) String name,
        @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 5000) String message) {
}
