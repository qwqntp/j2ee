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
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);
    private static final DateTimeFormatter DEPARTURE_DATE =
            DateTimeFormatter.ofPattern("d MMM yyyy 'at' HH:mm", Locale.ENGLISH);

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
        send(to, "Reset your Hành Trình password",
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
        send(to, "Verify your Hành Trình email",
                "Use this link to verify your email address:\n"
                        + link
                        + "\n\nThis link expires in 2 days and can only be used once.",
                link, authEmailHtml("Confirm your email",
                        "Confirm your email address to receive updates about your account and journeys.",
                        "Verify email", link, "This link expires in 2 days and can only be used once."));
    }

    /** Synchronous security delivery; callers record uncertain SMTP outcomes without logging secrets. */
    public void sendSecurityEmailNow(String type, String to, String token) {
        if ("EMAIL_CHANGE_PROOF".equals(type) || "EMAIL_CHANGE".equals(type) || "EMAIL_CHANGED".equals(type)) {
            boolean proof = "EMAIL_CHANGE_PROOF".equals(type);
            boolean changed = "EMAIL_CHANGED".equals(type);
            String link = changed ? buildLink(frontendUrl, "/account/profile")
                    : proof ? null : buildLink(frontendUrl, "/verify-email-change?token=" + token);
            String body = changed ? "Your account email was changed. If this was not you, secure your account immediately.\n\n"
                    + "Review your account: " + link
                    : proof ? "Your email change confirmation code is:\n\n" + token
                            + "\n\nIt expires in 10 minutes and can only be used once."
                    : "Confirm your new email address using this link:\n" + link
                            + "\n\nIt expires in 30 minutes and can only be used once.";
            String html = changed
                    ? securityEmailHtml("Email changed", "Your account email was changed.",
                            "Review account", link, "If you did not make this change, secure your account immediately.")
                    : proof
                    ? securityEmailHtml("Confirm your identity", "Your email change confirmation code is: " + token,
                            "Review account", buildLink(frontendUrl, "/account/profile"),
                            "This code expires in 10 minutes and can only be used once.")
                    : authEmailHtml("Confirm your new email", "Confirm the new email address for your account.",
                            "Confirm email", link, "This link expires in 30 minutes and can only be used once.");
            try {
                JavaMailSender sender = requireBusinessSender();
                var message = sender.createMimeMessage();
                var helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED, "UTF-8");
                helper.setFrom(from);
                helper.setTo(to);
                helper.setSubject(changed ? "Your account email was changed"
                        : proof ? "Your email change confirmation code" : "Confirm your new email");
                helper.setText(body, html);
                sender.send(message);
                return;
            } catch (Exception ignored) {
                throw new IllegalStateException("Security email delivery failed");
            }
        }
        if ("PASSWORD_CHANGED".equals(type)) {
            String profileLink = buildLink(frontendUrl, "/account/profile");
            try {
                JavaMailSender sender = requireBusinessSender();
                var message = sender.createMimeMessage();
                var helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED, "UTF-8");
                helper.setFrom(from);
                helper.setTo(to);
                helper.setSubject("Your Hành Trình password was changed");
                helper.setText("Your account password was changed.\n\n"
                                + "If this wasn't you, review your account: " + profileLink,
                        securityEmailHtml("Password changed",
                                "The password for your Hành Trình account has been changed.",
                                "Review account", profileLink,
                                "If you did not make this change, secure your account immediately."));
                sender.send(message);
                return;
            } catch (Exception ignored) {
                throw new IllegalStateException("Security email delivery failed");
            }
        }
        boolean reset = "PASSWORD_RESET".equals(type);
        if (!reset && !"EMAIL_VERIFICATION".equals(type)) {
            throw new IllegalArgumentException("Invalid security email");
        }
        String link = buildLink(frontendUrl, (reset ? "/reset-password?token=" : "/verify-email?token=") + token);
        String validity = reset ? "This link expires in 30 minutes and can only be used once."
                : "This link expires in 2 days and can only be used once.";
        String body = (reset ? "Use this link to reset your password:\n" : "Use this link to verify your email address:\n")
                + link + "\n\n" + validity;
        String html = reset
                ? authEmailHtml("Reset your password", "Use the link below to choose a new password for your account.",
                        "Reset password", link, validity)
                : authEmailHtml("Confirm your email", "Confirm your email address to receive updates about your account and journeys.",
                        "Verify email", link, validity);
        try {
            JavaMailSender sender = requireBusinessSender();
            var message = sender.createMimeMessage();
            var helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(reset ? "Reset your Hành Trình password" : "Verify your Hành Trình email");
            helper.setText(body, html);
            sender.send(message);
        } catch (Exception ignored) {
            throw new IllegalStateException("Security email delivery failed");
        }
    }

    @Async
    public void sendBookingConfirmation(String to, String bookingCode, BigDecimal totalAmount) {
        String link = buildLink(frontendUrl, "/account/bookings");
        send(to, "Booking confirmed - " + bookingCode,
                "Your booking " + bookingCode + " has been created."
                        + "\nTotal: " + formatVnd(totalAmount)
                        + "\n\nThank you for booking with us.",
                null, businessEmailHtml("Booking received", "Your booking has been created.",
                        bookingCode, null, null, null, totalAmount, "Pending", "Booking total", link));
    }

    @Async
    public void sendBookingCancellation(String to, String bookingCode) {
        String link = buildLink(frontendUrl, "/account/bookings");
        send(to, "Booking cancelled - " + bookingCode,
                "Your booking " + bookingCode + " has been cancelled."
                        + "\n\nIf this was not expected, please contact support.",
                null, businessEmailHtml("Booking cancelled", "Your booking has been cancelled.",
                        bookingCode, null, null, null, null, "Cancelled", "Booking total", link));
    }

    /** Synchronous business delivery: failures are visible to the outbox consumer. */
    public void sendBusinessEmail(String type, String to, String code, BigDecimal total,
                                  Long bookingId, String tourName,
                                  LocalDateTime departureStart, LocalDateTime departureEnd) {
        BusinessEmailContent content = businessEmailContent(type, code);
        if (to == null || to.isBlank()) throw new IllegalArgumentException("Recipient missing");

        String bookingPath = bookingId == null
                ? "/account/bookings"
                : "/account/bookings/" + bookingId;
        String bookingLink = buildLink(frontendUrl, bookingPath);
        String plainText = businessEmailPlainText(content, code, tourName,
                departureStart, departureEnd, total, bookingLink);
        String html = businessEmailHtml(content.title(), content.message(), code,
                tourName, departureStart, departureEnd, total, content.status(),
                content.amountLabel(), bookingLink);

        JavaMailSender sender = requireBusinessSender();
        var message = sender.createMimeMessage();
        try {
            var helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(content.subject());
            helper.setText(plainText, html);
            sender.send(message);
        } catch (Exception exception) {
            throw exception instanceof RuntimeException runtimeException
                    ? runtimeException
                    : new IllegalStateException("Business email delivery failed", exception);
        }
    }

    public JavaMailSender requireBusinessSender() {
        if (mailHost == null || mailHost.isBlank()) {
            throw new IllegalStateException("Business email is not configured");
        }
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) throw new IllegalStateException("Business email is not configured");
        return sender;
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
            if (manualLink != null) {
                log.warn("Failed to send email '{}'", subject);
            } else {
                log.warn("Failed to send email '{}' to {}: {}", subject, to, exception.getMessage());
            }
        }
    }

    private static String authEmailHtml(String title, String explanation, String action,
                                        String link, String validity) {
        return emailFrame(title, explanation, "",
                actionButton(action, link),
                validity + " If you did not request this email, you can ignore it.",
                fallbackLink(link));
    }

    private static String securityEmailHtml(String title, String explanation, String action,
                                            String link, String note) {
        return emailFrame(title, explanation, "",
                actionButton(action, link), note, fallbackLink(link));
    }

    private static String businessEmailHtml(String title, String explanation, String bookingCode,
                                            String tourName, LocalDateTime departureStart,
                                            LocalDateTime departureEnd, BigDecimal total,
                                            String status, String amountLabel, String bookingLink) {
        StringBuilder rows = new StringBuilder();
        appendDetail(rows, "Booking reference", bookingCode);
        appendDetail(rows, "Tour", tourName);
        appendDetail(rows, "Departure", departureWindow(departureStart, departureEnd));
        appendDetail(rows, "Status", status);
        appendDetail(rows, amountLabel, formatVnd(total));
        if (rows.length() > 0) rows.append("</table>");
        return emailFrame(title, explanation, rows.toString(),
                actionButton("View booking", bookingLink),
                "Keep this message for your booking details.",
                fallbackLink(bookingLink));
    }

    private static String businessEmailPlainText(BusinessEmailContent content, String bookingCode,
                                                 String tourName, LocalDateTime departureStart,
                                                 LocalDateTime departureEnd, BigDecimal total,
                                                 String bookingLink) {
        StringBuilder text = new StringBuilder(content.message())
                .append("\n\nBooking reference: ").append(bookingCode);
        appendPlainDetail(text, "Tour", tourName);
        appendPlainDetail(text, "Departure", departureWindow(departureStart, departureEnd));
        appendPlainDetail(text, "Status", content.status());
        appendPlainDetail(text, content.amountLabel(), formatVnd(total));
        return text.append("\n\nView booking: ").append(bookingLink).toString();
    }

    private static String emailFrame(String title, String explanation, String details,
                                     String action, String note, String fallback) {
        return """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <meta name="color-scheme" content="light">
                  <style>
                    @media only screen and (max-width: 620px) {
                      .email-content { padding: 28px 22px !important; }
                      .email-header { padding: 25px 22px !important; }
                    }
                  </style>
                </head>
                <body style="margin:0;padding:0;background-color:#f3f1e9;color:#26332d;">
                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" bgcolor="#f3f1e9" style="width:100%%;background-color:#f3f1e9;">
                    <tr><td align="center" style="padding:28px 12px;">
                      <!--[if mso]><table role="presentation" width="600" cellspacing="0" cellpadding="0" border="0"><tr><td><![endif]-->
                      <table class="email-container" role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" bgcolor="#fffefa" style="width:100%%;max-width:600px;background-color:#fffefa;border:1px solid #d9dfd4;">
                        <tr>
                          <td class="email-header" bgcolor="#214e45" style="padding:27px 38px;background-color:#214e45;">
                            <p style="margin:0;color:#fffefa;font-family:Georgia,'Times New Roman',serif;font-size:23px;line-height:1.2;letter-spacing:.02em;">Hành Trình</p>
                          </td>
                        </tr>
                        <tr>
                          <td class="email-content" style="padding:38px 40px 34px;font-family:Arial,Helvetica,sans-serif;">
                            <h1 style="margin:0 0 15px;color:#214e45;font-family:Georgia,'Times New Roman',serif;font-size:30px;font-weight:normal;line-height:1.2;">%s</h1>
                            <p style="margin:0 0 25px;color:#35433b;font-family:Arial,Helvetica,sans-serif;font-size:16px;line-height:1.65;">%s</p>
                            %s
                            %s
                            <p style="margin:25px 0 0;color:#58665d;font-family:Arial,Helvetica,sans-serif;font-size:13px;line-height:1.6;">%s</p>
                            %s
                          </td>
                        </tr>
                        <tr>
                          <td bgcolor="#f5f5ee" style="padding:20px 40px;border-top:1px solid #d9dfd4;background-color:#f5f5ee;">
                            <p style="margin:0;color:#5f6b61;font-family:Arial,Helvetica,sans-serif;font-size:12px;line-height:1.6;">Hành Trình · This message relates to your account or booking.</p>
                          </td>
                        </tr>
                      </table>
                      <!--[if mso]></td></tr></table><![endif]-->
                    </td></tr>
                  </table>
                </body>
                </html>
                """.formatted(escape(title), escape(explanation), details, action,
                escape(note), fallback);
    }

    private static String actionButton(String label, String link) {
        String safeLink = escape(link);
        return """
                <table role="presentation" cellspacing="0" cellpadding="0" border="0" style="margin:0;">
                  <tr><td align="center" bgcolor="#214e45" style="background-color:#214e45;">
                    <a href="%s" style="display:inline-block;padding:14px 24px;color:#ffffff;font-family:Arial,Helvetica,sans-serif;font-size:15px;font-weight:bold;line-height:1.2;text-decoration:none;">%s</a>
                  </td></tr>
                </table>
                """.formatted(safeLink, escape(label));
    }

    private static String fallbackLink(String link) {
        String safeLink = escape(link);
        return """
                <p style="margin:8px 0 0;color:#58665d;font-family:Arial,Helvetica,sans-serif;font-size:13px;line-height:1.6;">If the button does not work, copy and paste this link into your browser:</p>
                <p style="margin:5px 0 0;overflow-wrap:anywhere;word-break:break-all;font-family:Arial,Helvetica,sans-serif;font-size:13px;line-height:1.6;"><a href="%s" style="color:#214e45;text-decoration:underline;">%s</a></p>
                """.formatted(safeLink, safeLink);
    }

    private static void appendDetail(StringBuilder rows, String label, String value) {
        if (value == null || value.isBlank()) return;
        rows.append("""
                <tr>
                  <td style="padding:11px 0;border-bottom:1px solid #e4e8df;color:#667267;font-family:Arial,Helvetica,sans-serif;font-size:13px;line-height:1.5;">%s</td>
                  <td align="right" style="padding:11px 0;border-bottom:1px solid #e4e8df;color:#26332d;font-family:Arial,Helvetica,sans-serif;font-size:14px;font-weight:bold;line-height:1.5;">%s</td>
                </tr>
                """.formatted(escape(label), escape(value)));
        if (rows.indexOf("<table") < 0) {
            rows.insert(0, "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" border=\"0\" style=\"width:100%;margin:2px 0 27px;border-top:1px solid #e4e8df;\">");
        }
    }

    private static void appendPlainDetail(StringBuilder text, String label, String value) {
        if (value != null && !value.isBlank()) text.append("\n").append(label).append(": ").append(value);
    }

    private static String departureWindow(LocalDateTime start, LocalDateTime end) {
        if (start == null && end == null) return null;
        if (start == null) return DEPARTURE_DATE.format(end);
        if (end == null) return DEPARTURE_DATE.format(start);
        return DEPARTURE_DATE.format(start) + " – " + DEPARTURE_DATE.format(end);
    }

    private static String formatVnd(BigDecimal amount) {
        if (amount == null) return null;
        DecimalFormat formatter = new DecimalFormat("#,##0",
                DecimalFormatSymbols.getInstance(Locale.forLanguageTag("vi-VN")));
        formatter.setRoundingMode(RoundingMode.HALF_UP);
        return formatter.format(amount) + " ₫";
    }

    private static BusinessEmailContent businessEmailContent(String type, String code) {
        return switch (type) {
            case "BOOKING_CREATED" -> new BusinessEmailContent(
                    "Booking received - " + code, "Booking received",
                    "We have received your booking. Here are the details for your journey.",
                    "Pending", "Booking total");
            case "BOOKING_CANCELLED" -> new BusinessEmailContent(
                    "Booking cancelled - " + code, "Booking cancelled",
                    "Your booking has been cancelled. The details are included below.",
                    "Cancelled", "Booking total");
            case "BOOKING_EXPIRED" -> new BusinessEmailContent(
                    "Booking expired - " + code, "Booking expired",
                    "Your booking has expired. The details are included below.",
                    "Expired", "Booking total");
            case "PAYMENT_SUCCEEDED" -> new BusinessEmailContent(
                    "Payment received - " + code, "Payment received",
                    "Your booking payment is complete. Keep this summary for your records.",
                    "Paid", "Amount paid");
            case "BOOKING_CONFIRMED" -> new BusinessEmailContent(
                    "Booking confirmed - " + code, "Your journey is confirmed",
                    "Your booking is confirmed. We look forward to welcoming you.",
                    "Confirmed", "Booking total");
            case "DEPARTURE_RESCHEDULED" -> new BusinessEmailContent(
                    "Departure rescheduled - " + code, "Departure rescheduled",
                    "The departure for your booking has changed. Review the updated details below.",
                    "Confirmed", "Booking total");
            case "DEPARTURE_REMINDER" -> new BusinessEmailContent(
                    "Upcoming tour departure - " + code, "Your departure is approaching",
                    "Your confirmed tour departure is coming up. Review the details before you travel.",
                    "Confirmed", "Booking total");
            default -> throw new IllegalArgumentException("Unsupported business email");
        };
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private record BusinessEmailContent(String subject, String title, String message,
                                        String status, String amountLabel) {}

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
