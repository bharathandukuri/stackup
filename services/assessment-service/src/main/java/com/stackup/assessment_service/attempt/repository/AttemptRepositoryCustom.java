package com.stackup.assessment_service.attempt.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AttemptRepositoryCustom {

    List<UUID> findExpiredInProgressIds(Instant graceCutoff, int limit);
}
