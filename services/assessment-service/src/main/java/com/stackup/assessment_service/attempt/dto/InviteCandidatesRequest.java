package com.stackup.assessment_service.attempt.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record InviteCandidatesRequest(
        @NotEmpty(message = "At least one email address is required")
        @Size(max = 500, message = "Cannot invite more than 500 email addresses per request")
        List<
                @NotBlank(message = "Email must not be blank")
                @Email(message = "Must be a valid email address")
                @Size(max = 320, message = "Email must be 320 characters or fewer")
                String> emails) {
}
