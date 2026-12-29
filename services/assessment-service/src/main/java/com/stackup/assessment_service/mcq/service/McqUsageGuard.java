package com.stackup.assessment_service.mcq.service;

import java.util.Collection;
import java.util.UUID;

public interface McqUsageGuard {

    boolean isUsedInPublishedAssessment(UUID mcqId);

    boolean isAnyUsedInPublishedAssessment(Collection<UUID> mcqIds);
}
