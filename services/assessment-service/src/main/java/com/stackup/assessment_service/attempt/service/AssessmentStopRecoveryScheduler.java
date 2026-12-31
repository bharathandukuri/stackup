package com.stackup.assessment_service.attempt.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "app.attempt.stop-recovery.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class AssessmentStopRecoveryScheduler {

    private final AssessmentStopRecoveryJob recoveryJob;

    public AssessmentStopRecoveryScheduler(AssessmentStopRecoveryJob recoveryJob) {
        this.recoveryJob = recoveryJob;
    }

    @Scheduled(fixedDelayString = "${app.attempt.stop-recovery.poll-delay:5s}")
    public void recoverPendingStops() {
        recoveryJob.processPendingStops();
    }
}
