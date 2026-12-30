package com.stackup.assessment_service.assessment.dto;

import java.util.UUID;

public record AssessmentOptionResponse(
        UUID id,
        int optionOrder,
        String labelMarkdown,
        boolean correct) {
}
