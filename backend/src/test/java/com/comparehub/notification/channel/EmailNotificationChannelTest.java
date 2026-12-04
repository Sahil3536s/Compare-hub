package com.comparehub.notification.channel;

import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EmailNotificationChannelTest {

    @Test
    void disabledWhenSmtpHostIsBlankEvenIfEnabledFlagTrue() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailNotificationChannel channel = new EmailNotificationChannel();
        channel.setMailSender(mailSender);
        ReflectionTestUtils.setField(channel, "emailEnabled", true);
        ReflectionTestUtils.setField(channel, "smtpHost", "   ");

        assertThat(channel.isEnabled()).isFalse();

        EmailNotificationChannel.DeliveryOutcome outcome =
                channel.sendEmailWithRetry("user@example.com", "Test", "Body");

        assertThat(outcome.delivered()).isFalse();
        assertThat(outcome.attempts()).isZero();
        assertThat(outcome.errorMessage()).contains("SPRING_MAIL_HOST");
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void retriesTransientMailFailuresAndReportsDeliveryOnlyAfterSuccess() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        doThrow(new MailSendException("Temporary SMTP error"))
                .doNothing()
                .when(mailSender).send(any(SimpleMailMessage.class));

        EmailNotificationChannel channel = new EmailNotificationChannel(true, "alerts@comparehub.local", mailSender);
        ReflectionTestUtils.setField(channel, "maxRetries", 2);

        EmailNotificationChannel.DeliveryOutcome outcome =
                channel.sendEmailWithRetry("user@example.com", "Alert", "Price dropped");

        assertThat(outcome.delivered()).isTrue();
        assertThat(outcome.attempts()).isEqualTo(2);
        assertThat(outcome.retryCount()).isEqualTo(1);
        assertThat(outcome.errorMessage()).isNull();
        verify(mailSender, times(2)).send(any(SimpleMailMessage.class));
    }

    @Test
    void returnsFailureOutcomeWithRetryCountAfterAllRetriesExhausted() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        doThrow(new MailSendException("SMTP auth rejected")).when(mailSender).send(any(SimpleMailMessage.class));

        EmailNotificationChannel channel = new EmailNotificationChannel(true, "alerts@comparehub.local", mailSender);
        ReflectionTestUtils.setField(channel, "maxRetries", 2);

        EmailNotificationChannel.DeliveryOutcome outcome =
                channel.sendEmailWithRetry("user@example.com", "Alert", "Price dropped");

        assertThat(outcome.delivered()).isFalse();
        assertThat(outcome.attempts()).isEqualTo(3);
        assertThat(outcome.retryCount()).isEqualTo(2);
        assertThat(outcome.errorMessage()).contains("SMTP auth rejected");
        verify(mailSender, times(3)).send(any(SimpleMailMessage.class));
    }
}
