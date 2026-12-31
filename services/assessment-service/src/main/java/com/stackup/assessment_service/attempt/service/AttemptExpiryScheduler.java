package com.stackup.assessment_service.attempt.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "app.attempt.expiry.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class AttemptExpiryScheduler {

    private final AttemptExpiryJob expiryJob;

    public AttemptExpiryScheduler(AttemptExpiryJob expiryJob) {
        this.expiryJob = expiryJob;
    }

    @Scheduled(fixedDelayString = "${app.attempt.expiry.poll-delay:10s}")
    public void expireOverdueAttempts() {
        expiryJob.runExpiryPass();
    }
}
