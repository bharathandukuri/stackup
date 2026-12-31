package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.attempt.repository.AssessmentStopMarkerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class AssessmentStopRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(AssessmentStopRecoveryJob.class);

    private final AssessmentStopMarkerRepository stopMarkerRepository;
    private final AttemptService attemptService;
    private final int batchSize;

    public AssessmentStopRecoveryJob(
            AssessmentStopMarkerRepository stopMarkerRepository,
            AttemptService attemptService,
            @Value("${app.attempt.stop-recovery.batch-size:20}") int batchSize) {
        this.stopMarkerRepository = stopMarkerRepository;
        this.attemptService = attemptService;
        this.batchSize = Math.max(1, batchSize);
    }

    public StopRecoveryResult processPendingStops() {
        List<UUID> pendingIds = stopMarkerRepository.findPendingStopAssessmentIds(batchSize);
        if (pendingIds.isEmpty()) {
            return new StopRecoveryResult(0, 0, 0);
        }

        int completed = 0;
        int failed = 0;
        for (UUID assessmentId : pendingIds) {
            try {
                if (attemptService.completePendingStop(assessmentId)) {
                    completed++;
                }
            } catch (RuntimeException ex) {
                failed++;
                log.error("Failed to complete pending stop for assessment {}: {}", assessmentId, ex.getMessage(), ex);
            }
        }
        return new StopRecoveryResult(pendingIds.size(), completed, failed);
    }

    public record StopRecoveryResult(int pendingCount, int completedCount, int failedCount) {
    }
}
