package com.stackup.assessment_service.attempt.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "app.mail.outbox.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class InvitationOutboxScheduler {

    private final InvitationOutboxWorker worker;

    public InvitationOutboxScheduler(InvitationOutboxWorker worker) {
        this.worker = worker;
    }

    @Scheduled(fixedDelayString = "${app.mail.outbox.poll-delay:2s}")
    public void pollOutbox() {
        worker.processNextBatch();
    }
}
