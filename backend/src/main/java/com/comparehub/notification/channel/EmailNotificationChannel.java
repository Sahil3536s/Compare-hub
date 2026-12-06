package com.comparehub.notification.channel;

import com.comparehub.model.Notification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Email notification channel backed by Spring JavaMailSender with bounded retry handling.
 * Only reports enabled/delivered when SMTP is configured and send succeeds without error.
 */
@Slf4j
@Component
public class EmailNotificationChannel implements NotificationChannel {

    public record DeliveryOutcome(boolean delivered, int attempts, int retryCount, String errorMessage) {}

    @Value("${app.notifications.email.enabled:false}")
    private boolean emailEnabled = false;

    @Value("${spring.mail.host:}")
    private String smtpHost = "";

    @Value("${app.notifications.email.from:alerts@comparehub.local}")
    private String fromAddress = "alerts@comparehub.local";

    @Value("${app.notifications.email.max-retries:2}")
    private int maxRetries = 2;

    @Value("${app.notifications.email.retry-delay-ms:250}")
    private long retryDelayMs = 250L;

    private JavaMailSender mailSender;

    public EmailNotificationChannel() {
    }

    @Autowired(required = false)
    public void setMailSender(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    EmailNotificationChannel(boolean emailEnabled, String fromAddress, JavaMailSender mailSender) {
        this.emailEnabled = emailEnabled;
        this.smtpHost = "smtp.test.local";
        this.fromAddress = fromAddress;
        this.mailSender = mailSender;
        this.retryDelayMs = 0L;
    }

    @Override
    public String getChannelName() {
        return "EMAIL";
    }

    @Override
    public boolean isEnabled() {
        return emailEnabled && mailSender != null && smtpHost != null && !smtpHost.isBlank();
    }

    @Override
    public void send(Notification notification) {
        if (notification == null || notification.getUser() == null || notification.getUser().getEmail() == null) {
            throw new IllegalArgumentException("Recipient email is required.");
        }
        DeliveryOutcome outcome = sendEmailWithRetry(
                notification.getUser().getEmail(),
                notification.getTitle(),
                notification.getMessage()
        );
        if (!outcome.delivered()) {
            throw new IllegalStateException(outcome.errorMessage());
        }
    }

    public DeliveryOutcome sendEmailWithRetry(String toEmail, String subject, String body) {
        if (!emailEnabled) {
            return new DeliveryOutcome(false, 0, 0,
                    "Email notifications are disabled (EMAIL_NOTIFICATIONS_ENABLED=false).");
        }
        if (mailSender == null || smtpHost == null || smtpHost.isBlank()) {
            return new DeliveryOutcome(false, 0, 0,
                    "SMTP mail sender is not configured (missing SPRING_MAIL_HOST).");
        }
        if (toEmail == null || toEmail.isBlank()) {
            return new DeliveryOutcome(false, 0, 0, "Recipient email address is required.");
        }

        int totalAttempts = 1 + Math.max(0, maxRetries);
        String lastError = null;
        int attemptsMade = 0;

        for (int attempt = 1; attempt <= totalAttempts; attempt++) {
            attemptsMade = attempt;
            try {
                SimpleMailMessage mail = new SimpleMailMessage();
                mail.setFrom(fromAddress);
                mail.setTo(toEmail);
                mail.setSubject(subject);
                mail.setText(body);
                mailSender.send(mail);
                log.info("Confirmed email delivery to {} (attempts={})", toEmail, attempt);
                return new DeliveryOutcome(true, attempt, attempt - 1, null);
            } catch (RuntimeException ex) {
                lastError = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                log.warn("Email delivery attempt {}/{} failed for {}: {}", attempt, totalAttempts, toEmail, lastError);
                if (attempt < totalAttempts && retryDelayMs > 0) {
                    try {
                        Thread.sleep(retryDelayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }

        return new DeliveryOutcome(false, attemptsMade, Math.max(0, attemptsMade - 1), lastError);
    }

    public DeliveryOutcome sendVerificationEmail(String toEmail, String userName, String verificationLink) {
        String greeting = (userName != null && !userName.isBlank()) ? userName.trim() : "there";
        String body = String.format(
                "Hi %s,%n%nPlease verify your CompareHub email address using this single-use link (valid for 24 hours):%n%s%n%n"
                        + "If you did not create a CompareHub account, you can safely ignore this email.",
                greeting, verificationLink
        );
        return sendEmailWithRetry(toEmail, "Verify your CompareHub email address", body);
    }
}
