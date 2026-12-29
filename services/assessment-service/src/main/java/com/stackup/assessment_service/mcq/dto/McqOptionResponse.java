package com.stackup.assessment_service.mcq.dto;

import java.util.UUID;

public record McqOptionResponse(
        UUID id,
        int optionOrder,
        String labelMarkdown,
        boolean correct
) {
}
