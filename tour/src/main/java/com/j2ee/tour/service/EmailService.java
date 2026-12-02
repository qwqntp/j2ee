package com.j2ee.tour.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String mailHost;
    private final String from;
    private final String frontendUrl;

    public EmailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                        @Value("${spring.mail.host:}") String mailHost,
                        @Value("${app.mail.from:no-reply@tour.local}") String from,
                        @Value("${app.web.frontend-url:http://localhost:3000}") String frontendUrl) {
        this.mailSenderProvider = mailSenderProvider;
        this.mailHost = mailHost;
        this.from = from;
        this.frontendUrl = frontendUrl;
    }

    @Async
    public void sendPasswordReset(String to, String token) {
        String link = buildLink(frontendUrl, "/reset-password?token=" + token);
        send(to, "Reset your tour password",
                "Use this link to reset your password:\n"
                        + link
                        + "\n\nThis link expires in 30 minutes and can only be used once.",
                link, authEmailHtml("Reset your password",
                        "Use the link below to choose a new password for your account.",
                        "Reset password", link, "This link expires in 30 minutes and can only be used once."));
    }

    @Async
    public void sendEmailVerification(String to, String token) {
        String link = buildLink(frontendUrl, "/verify-email?token=" + token);
        send(to, "Verify your tour email",
                "Use this link to verify your email address:\n"
                        + link
                        + "\n\nThis link expires in 2 days and can only be used once.",
                link, authEmailHtml("Confirm your email",
                        "Confirm your email address to receive updates about your account and journeys.",
                        "Verify email", link, "This link expires in 2 days and can only be used once."));
    }

    @Async
    public void sendBookingConfirmation(String to, String bookingCode, BigDecimal totalAmount) {
        send(to, "Booking confirmed - " + bookingCode,
                "Your booking " + bookingCode + " has been created."
                        + "\nTotal: " + totalAmount
                        + "\n\nThank you for booking with us.",
                null);
    }

    @Async
    public void sendBookingCancellation(String to, String bookingCode) {
        send(to, "Booking cancelled - " + bookingCode,
                "Your booking " + bookingCode + " has been cancelled."
                        + "\n\nIf this was not expected, please contact support.",
                null);
    }

    private void send(String to, String subject, String body, String manualLink) {
        send(to, subject, body, manualLink, null);
    }

    private void send(String to, String subject, String body, String manualLink, String html) {
        if (to == null || to.isBlank()) {
            log.warn("Skipped email '{}': no recipient address is set", subject);
            return;
        }
        if (mailHost == null || mailHost.isBlank()) {
            log.warn("Skipped email '{}': spring.mail.host is not configured "
                    + "(set SPRING_MAIL_HOST or MAIL_HOST)", subject);
            logManualLink(subject, manualLink);
            return;
        }
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            log.warn("Skipped email '{}': no JavaMailSender bean is available; "
                    + "check spring.mail.* configuration", subject);
            return;
        }

        try {
            if (html == null) {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(from);
                message.setTo(to);
                message.setSubject(subject);
                message.setText(body);
                sender.send(message);
            } else {
                var message = sender.createMimeMessage();
                var helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED, "UTF-8");
                helper.setFrom(from);
                helper.setTo(to);
                helper.setSubject(subject);
                helper.setText(body, html);
                sender.send(message);
            }
        } catch (Exception exception) {
            // Email delivery must never break registration, booking, or cancellation.
            log.warn("Failed to send email '{}' to {}: {}",
                    subject, to, exception.getMessage());
        }
    }

    private static String authEmailHtml(String title, String explanation, String action, String link, String validity) {
        String safeLink = HtmlUtils.htmlEscape(link);
        return """
                <!doctype html>
                <html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1"></head>
                <body style="margin:0;padding:0;background:#f7f4ec;color:#26332d;">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="background:#f7f4ec;"><tr><td align="center" style="padding:32px 16px;">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:560px;background:#ffffff;border:1px solid #d8d2c4;">
                <tr><td style="padding:32px;font-family:Arial,sans-serif;">
                <p style="margin:0 0 28px;color:#214e45;font-family:Georgia,serif;font-size:22px;">Hành Trình</p>
                <h1 style="margin:0 0 16px;color:#214e45;font-family:Georgia,serif;font-size:30px;line-height:1.2;font-weight:normal;">%s</h1>
                <p style="margin:0 0 24px;font-size:15px;line-height:1.6;">%s</p>
                <table role="presentation" cellspacing="0" cellpadding="0"><tr><td bgcolor="#214e45" style="border-radius:3px;">
                <a href="%s" style="display:inline-block;padding:14px 24px;color:#ffffff;font-family:Arial,sans-serif;font-size:15px;font-weight:bold;text-decoration:none;">%s</a>
                </td></tr></table>
                <p style="margin:24px 0 8px;font-size:14px;line-height:1.6;">%s</p>
                <p style="margin:0 0 8px;font-size:13px;line-height:1.6;color:#5d685f;">If the button does not work, copy and paste this link into your browser:</p>
                <p style="margin:0;overflow-wrap:anywhere;word-break:break-all;font-size:13px;line-height:1.6;"><a href="%s" style="color:#214e45;">%s</a></p>
                <p style="margin:28px 0 0;padding-top:20px;border-top:1px solid #d8d2c4;color:#5d685f;font-size:13px;line-height:1.6;">If you did not request this email, you can ignore it.</p>
                </td></tr></table></td></tr></table></body></html>
                """.formatted(title, explanation, safeLink, action, validity, safeLink, safeLink);
    }

    /**
     * Dev fallback only: when no SMTP host is configured the token link cannot be delivered.
     * Logging it here lets a developer finish registration, email verification, or a password
     * reset by hand. The link contains a one-time token, so it is never logged when SMTP is
     * configured or when sending fails for another reason.
     */
    private void logManualLink(String subject, String manualLink) {
        if (manualLink == null || manualLink.isBlank()) {
            return;
        }
        log.warn("No SMTP configured; '{}' was not sent. Dev-only manual link: {}",
                subject, manualLink);
    }

    /**
     * Joins the configured frontend base URL with a route. A trailing slash in
     * {@code APP_FRONTEND_URL} (one or many) must never produce a {@code //}
     * path, because the resulting link would not match the frontend route.
     */
    static String buildLink(String baseUrl, String path) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String suffix = path.startsWith("/") ? path : "/" + path;
        return base + suffix;
    }
}
