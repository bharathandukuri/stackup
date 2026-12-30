package com.stackup.assessment_service.mcq.service;

import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.UUID;

@Service
public class PublishedAssessmentMcqUsageGuard implements McqUsageGuard {

    @Override
    public boolean isUsedInPublishedAssessment(UUID mcqId) {
        return false;
    }

    @Override
    public boolean isUsedInAnyAssessment(UUID mcqId) {
        return false;
    }

    @Override
    public boolean isAnyUsedInAssessment(Collection<UUID> mcqIds) {
        return false;
    }
}
