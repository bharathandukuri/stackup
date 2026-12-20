package com.stackup.assessment_service.common.mail.event;

import com.stackup.assessment_service.common.mail.config.MailAsyncConfig;
import com.stackup.assessment_service.common.mail.service.EmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Handles {@link SendEmailEvent} asynchronously after DB commit (or immediately outside a transaction).
 */
@Component
public class EmailEventListener {

    private static final Logger log = LoggerFactory.getLogger(EmailEventListener.class);

    private final EmailService emailService;

    public EmailEventListener(EmailService emailService) {
        this.emailService = emailService;
    }

    @Async(MailAsyncConfig.MAIL_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSendEmail(SendEmailEvent event) {
        try {
            emailService.send(event.recipient(), event.template());
        } catch (RuntimeException ex) {
            log.error("Async email dispatch failed for template '{}': {}",
                    event.template().templateKey(), ex.getMessage());
        }
    }
}
