package com.stackup.assessment_service.mcq.dto;

import jakarta.validation.constraints.NotBlank;

public record McqOptionRequest(
        @NotBlank(message = "Option label is required")
        String labelMarkdown,
        boolean correct
) {
}
