package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AttemptExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(AttemptExpiryJob.class);
    private static final int MAX_BATCHES_PER_TICK = 10;

    private final AttemptRepository attemptRepository;
    private final AttemptService attemptService;
    private final Clock clock;
    private final int batchSize;

    public AttemptExpiryJob(
            AttemptRepository attemptRepository,
            AttemptService attemptService,
            Clock clock,
            @Value("${app.attempt.expiry.batch-size:50}") int batchSize) {
        this.attemptRepository = attemptRepository;
        this.attemptService = attemptService;
        this.clock = clock;
        this.batchSize = Math.max(1, batchSize);
    }

    public ExpiryBatchResult runExpiryPass() {
        int totalCandidates = 0;
        int totalExpired = 0;
        int totalFailed = 0;

        for (int batch = 0; batch < MAX_BATCHES_PER_TICK; batch++) {
            ExpiryBatchResult result = processNextBatch();
            totalCandidates += result.candidateCount();
            totalExpired += result.expiredCount();
            totalFailed += result.failedCount();
            if (result.candidateCount() < batchSize || result.expiredCount() == 0) {
                break;
            }
        }
        return new ExpiryBatchResult(totalCandidates, totalExpired, totalFailed);
    }

    public ExpiryBatchResult processNextBatch() {
        Instant graceCutoff = clock.instant().minus(AttemptService.SAVE_GRACE_PERIOD);
        List<UUID> candidateIds = attemptRepository.findExpiredInProgressIds(graceCutoff, batchSize);
        if (candidateIds.isEmpty()) {
            return new ExpiryBatchResult(0, 0, 0);
        }

        int expired = 0;
        int failed = 0;
        for (UUID attemptId : candidateIds) {
            try {
                if (attemptService.expireAttemptIfPastGrace(attemptId)) {
                    expired++;
                }
            } catch (RuntimeException ex) {
                failed++;
                log.error("Failed to expire overdue attempt {}: {}", attemptId, ex.getMessage(), ex);
            }
        }

        return new ExpiryBatchResult(candidateIds.size(), expired, failed);
    }

    public record ExpiryBatchResult(int candidateCount, int expiredCount, int failedCount) {
    }
}
