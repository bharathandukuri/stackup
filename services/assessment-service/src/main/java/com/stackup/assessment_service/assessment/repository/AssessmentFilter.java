package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;

public record AssessmentFilter(
        AssessmentStatus status,
        AssessmentWindowState windowState,
        String search) {
}
