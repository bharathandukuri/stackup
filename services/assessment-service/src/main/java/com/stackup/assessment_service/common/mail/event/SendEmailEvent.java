package com.stackup.assessment_service.common.mail.event;

import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import org.springframework.util.Assert;

/**
 * Domain event requesting asynchronous email dispatch after the current transaction commits.
 */
public record SendEmailEvent(
        String recipient,
        EmailTemplate template
) {
    public SendEmailEvent {
        Assert.hasText(recipient, "recipient must not be blank");
        Assert.notNull(template, "template must not be null");
    }
}
