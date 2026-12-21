package com.stackup.assessment_service.common.mail.event;

import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.service.EmailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EmailEventListenerTest {

    @Mock
    private EmailService emailService;

    @InjectMocks
    private EmailEventListener listener;

    @Test
    void delegatesSendEmailEventAndSwallowsPostRetryFailure() {
        EmailTemplate template = new EmailTemplate.WelcomeEmail("Alice", "https://stackup.local/");
        SendEmailEvent event = new SendEmailEvent("alice@example.com", template);

        listener.onSendEmail(event);
        verify(emailService).send("alice@example.com", template);

        doThrow(new MailSendException("SMTP down")).when(emailService).send("alice@example.com", template);
        listener.onSendEmail(event);
    }
}
