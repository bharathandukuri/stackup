package com.stackup.assessment_service.attempt.service;

import java.util.List;
import java.util.UUID;

public record McqAnswerPayload(List<UUID> selectedOptionIds) {
}
