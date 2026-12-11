package com.j2ee.tour.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.Session;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EmailServiceTest {

    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void attachLogAppender() {
        logger = (Logger) LoggerFactory.getLogger(EmailService.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachLogAppender() {
        logger.detachAppender(appender);
    }

    private String logs() {
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void emailChangeMessagesUseBrandedMultipartAndEscapeProof() throws Exception {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        CapturingMailSender sender = new CapturingMailSender();
        when(provider.getIfAvailable()).thenReturn(sender);
        EmailService service = new EmailService(provider, "smtp.example.com", "from@example.com",
                "https://example.com");
        service.sendSecurityEmailNow("EMAIL_CHANGE_PROOF", "old@example.com", "test<proof>&");
        Multipart parts = (Multipart) ((Multipart) sender.captured.getContent()).getBodyPart(0).getContent();
        assertThat((String) parts.getBodyPart(0).getContent()).contains("test<proof>&", "10 minutes");
        assertThat((String) parts.getBodyPart(1).getContent())
                .contains("Hành Trình", "test&lt;proof&gt;&amp;", "10 minutes")
                .doesNotContain("test<proof>&");
        service.sendSecurityEmailNow("EMAIL_CHANGE", "new@example.com", "test-token");
        parts = (Multipart) ((Multipart) sender.captured.getContent()).getBodyPart(0).getContent();
        assertThat((String) parts.getBodyPart(0).getContent()).contains("/verify-email-change?token=test-token");
        assertThat((String) parts.getBodyPart(1).getContent()).contains("Hành Trình", "/verify-email-change?token=test-token");
        service.sendSecurityEmailNow("EMAIL_CHANGED", "old@example.com", null);
        parts = (Multipart) ((Multipart) sender.captured.getContent()).getBodyPart(0).getContent();
        assertThat((String) parts.getBodyPart(1).getContent()).contains("Hành Trình", "account/profile");
        assertThat(logs()).doesNotContain("test<proof>&", "test-token");
    }

    @Test
    @SuppressWarnings("unchecked")
    void emailChangeMailFailureDoesNotExposeProofInErrorOrLogs() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        JavaMailSender sender = mock(JavaMailSender.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenAnswer(call -> new JavaMailSenderImpl().createMimeMessage());
        doThrow(new MailSendException("provider leak secret-proof")).when(sender).send(any(MimeMessage.class));
        EmailService service = new EmailService(provider, "smtp.example.com", "from@example.com", "https://example.com");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                service.sendSecurityEmailNow("EMAIL_CHANGE_PROOF", "old@example.com", "secret-proof"))
                .hasMessage("Security email delivery failed").hasNoCause();
        assertThat(logs()).doesNotContain("secret-proof");
    }

    @Test
    @SuppressWarnings("unchecked")
    void verificationEmailIncludesBrandedHtmlAndPlainTextWithTheSameLink() throws Exception {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        CapturingMailSender sender = new CapturingMailSender();
        when(provider.getIfAvailable()).thenReturn(sender);
        EmailService service = new EmailService(provider, "smtp.example.com", "from@example.com", "https://example.com");

        service.sendEmailVerification("user@example.com", "test-token");

        Multipart parts = (Multipart) ((Multipart) sender.captured.getContent()).getBodyPart(0).getContent();
        String plain = (String) parts.getBodyPart(0).getContent();
        String html = (String) parts.getBodyPart(1).getContent();
        assertThat(plain).contains("https://example.com/verify-email?token=test-token", "2 days");
        assertThat(html).contains("Confirm your email", "Verify email", "https://example.com/verify-email?token=test-token", "2 days", "Hành Trình");
    }

    @Test
    @SuppressWarnings("unchecked")
    void resetEmailIncludesBrandedHtmlAndPlainTextWithTheSameLink() throws Exception {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        CapturingMailSender sender = new CapturingMailSender();
        when(provider.getIfAvailable()).thenReturn(sender);
        EmailService service = new EmailService(provider, "smtp.example.com", "from@example.com", "https://example.com");

        service.sendPasswordReset("user@example.com", "test-token");

        Multipart parts = (Multipart) ((Multipart) sender.captured.getContent()).getBodyPart(0).getContent();
        String plain = (String) parts.getBodyPart(0).getContent();
        String html = (String) parts.getBodyPart(1).getContent();
        assertThat(plain).contains("https://example.com/reset-password?token=test-token", "30 minutes", "once");
        assertThat(html).contains("Reset your password", "Reset password", "https://example.com/reset-password?token=test-token", "30 minutes", "once");
    }

    @Test
    @SuppressWarnings("unchecked")
    void passwordChangedNotificationUsesTheSharedBrandedHtmlTemplate() throws Exception {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        CapturingMailSender sender = new CapturingMailSender();
        when(provider.getIfAvailable()).thenReturn(sender);
        EmailService service = new EmailService(provider, "smtp.example.com", "from@example.com",
                "https://example.com");

        service.sendSecurityEmailNow("PASSWORD_CHANGED", "user@example.com", null);

        Multipart parts = (Multipart) ((Multipart) sender.captured.getContent())
                .getBodyPart(0).getContent();
        String plain = (String) parts.getBodyPart(0).getContent();
        String html = (String) parts.getBodyPart(1).getContent();
        assertThat(plain).contains("password was changed", "https://example.com/account/profile");
        assertThat(html).contains("Hành Trình", "Password changed", "Review account",
                "https://example.com/account/profile", "role=\"presentation\"");
    }

    @Test
    @SuppressWarnings("unchecked")
    void securityEmailTemplatesWriteSyntheticLocalHtmlPreviews() throws Exception {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        CapturingMailSender sender = new CapturingMailSender();
        when(provider.getIfAvailable()).thenReturn(sender);
        EmailService service = new EmailService(provider, "smtp.example.com", "from@example.com",
                "https://example.invalid");
        Path previewDirectory = Path.of("target", "email-previews");
        Files.createDirectories(previewDirectory);

        service.sendEmailVerification("traveler@example.invalid", "synthetic-verify-token");
        String verificationHtml = htmlPart(sender.captured);
        Files.writeString(previewDirectory.resolve("email-verification.html"), verificationHtml);
        Files.writeString(previewDirectory.resolve("email-change-verification.html"), verificationHtml);

        service.sendPasswordReset("traveler@example.invalid", "synthetic-reset-token");
        Files.writeString(previewDirectory.resolve("password-reset.html"), htmlPart(sender.captured));

        service.sendSecurityEmailNow("PASSWORD_CHANGED", "traveler@example.invalid", null);
        Files.writeString(previewDirectory.resolve("password-changed.html"), htmlPart(sender.captured));

        assertThat(verificationHtml).contains("https://example.invalid/verify-email?token=synthetic-verify-token");
        assertThat(Files.exists(previewDirectory.resolve("email-change-verification.html"))).isTrue();
        assertThat(Files.exists(previewDirectory.resolve("password-changed.html"))).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void dynamicVerificationLinkIsEscapedInHtmlButRemainsUsableInPlainText() throws Exception {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        CapturingMailSender sender = new CapturingMailSender();
        when(provider.getIfAvailable()).thenReturn(sender);
        EmailService service = new EmailService(provider, "smtp.example.com", "from@example.com",
                "https://example.com");

        service.sendEmailVerification("user@example.com", "part&two");

        Multipart parts = (Multipart) ((Multipart) sender.captured.getContent())
                .getBodyPart(0).getContent();
        String plain = (String) parts.getBodyPart(0).getContent();
        String html = (String) parts.getBodyPart(1).getContent();
        assertThat(plain).contains("https://example.com/verify-email?token=part&two");
        assertThat(html).contains("token=part&amp;two");
        assertThat(html).doesNotContain("token=part&two");
    }

    @Test
    @SuppressWarnings("unchecked")
    void missingMailConfigurationLogsVerificationLinkForManualUse() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        EmailService service = new EmailService(provider, "", "from@example.com",
                "http://localhost:3000");

        assertDoesNotThrow(() ->
                service.sendEmailVerification("user@example.com", "verify-token"));

        verifyNoInteractions(provider);
        assertTrue(logs().contains("spring.mail.host"));
        assertFalse(logs().contains("verify-token"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void missingMailConfigurationNeverLogsPasswordResetToken() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        EmailService service = new EmailService(provider, "", "from@example.com",
                "http://localhost:3000");

        assertDoesNotThrow(() ->
                service.sendPasswordReset("user@example.com", "reset-token"));

        verifyNoInteractions(provider);
        assertTrue(logs().contains("spring.mail.host"));
        assertFalse(logs().contains("reset-token"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void blankRecipientIsSkippedWithAWarningAndNoToken() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        EmailService service = new EmailService(provider, "smtp.example.com",
                "from@example.com", "http://localhost:3000");

        assertDoesNotThrow(() -> service.sendPasswordReset(" ", "reset-token"));

        verifyNoInteractions(provider);
        assertTrue(logs().contains("no recipient address"));
        assertFalse(logs().contains("reset-token"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void missingSenderBeanIsSkippedWithAWarningAndNoToken() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        EmailService service = new EmailService(provider, "smtp.example.com",
                "from@example.com", "http://localhost:3000");

        assertDoesNotThrow(() ->
                service.sendEmailVerification("user@example.com", "verify-token"));

        assertTrue(logs().contains("no JavaMailSender bean"));
        assertFalse(logs().contains("verify-token"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void mailSendFailureDoesNotLogSensitiveProviderError() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        JavaMailSender sender = mock(JavaMailSender.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenAnswer(invocation -> new JavaMailSenderImpl().createMimeMessage());
        doThrow(new MailSendException("smtp down"))
                .when(sender).send(any(MimeMessage.class));
        EmailService service = new EmailService(provider, "smtp.example.com",
                "from@example.com", "http://localhost:3000");

        assertDoesNotThrow(() -> service.sendEmailVerification(
                "user@example.com", "verify-token"));

        assertTrue(logs().contains("Failed to send email"));
        assertFalse(logs().contains("smtp down"));
        assertFalse(logs().contains("verify-token"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void configuredMailIsSent() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        JavaMailSender sender = mock(JavaMailSender.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenAnswer(invocation -> new JavaMailSenderImpl().createMimeMessage());
        EmailService service = new EmailService(provider, "smtp.example.com",
                "from@example.com", "http://localhost:3000");

        service.sendEmailVerification("user@example.com", "verify-token");

        verify(sender).send(any(MimeMessage.class));
        assertFalse(logs().contains("verify-token"));
    }

    @Test
    void frontendUrlWithTrailingSlashesNeverProducesADoubleSlash() {
        assertThat(EmailService.buildLink("http://localhost:3000", "/verify-email?token=t"))
                .isEqualTo("http://localhost:3000/verify-email?token=t");
        assertThat(EmailService.buildLink("http://localhost:3000/", "/verify-email?token=t"))
                .isEqualTo("http://localhost:3000/verify-email?token=t");
        assertThat(EmailService.buildLink("http://localhost:3000///", "/reset-password?token=t"))
                .isEqualTo("http://localhost:3000/reset-password?token=t");
        assertThat(EmailService.buildLink("https://example.com/app/", "verify-email?token=t"))
                .isEqualTo("https://example.com/app/verify-email?token=t");
    }

    @Test
    @SuppressWarnings("unchecked")
    void trailingSlashFrontendUrlDoesNotLogToken() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        EmailService service = new EmailService(provider, "", "from@example.com",
                "http://localhost:3000/");

        service.sendEmailVerification("user@example.com", "verify-token");

        assertFalse(logs().contains("verify-token"));
    }

    @Test
    void smtpTimeoutsAndUtf8EncodingAreConfigured() throws Exception {
        Properties properties = new Properties();
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("application.properties")) {
            assertNotNull(input, "application.properties must be on the test classpath");
            properties.load(input);
        }

        assertThat(smtpTimeoutMillis(properties, "connectiontimeout")).isBetween(5_000, 10_000);
        assertThat(smtpTimeoutMillis(properties, "timeout")).isBetween(5_000, 10_000);
        assertThat(smtpTimeoutMillis(properties, "writetimeout")).isBetween(5_000, 10_000);
        assertThat(properties.getProperty("spring.mail.default-encoding")).isEqualTo("UTF-8");
    }

    @Test
    void vietnameseSubjectAndBodySurviveMimeEncoding() throws Exception {
        CapturingMailSender sender = new CapturingMailSender();
        sender.setHost("smtp.example.com");
        sender.setDefaultEncoding("UTF-8");

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("from@example.com");
        message.setTo("nguoi.dung@example.com");
        message.setSubject("Xác nhận đặt tour Hành Trình");
        message.setText("Chào bạn, chuyến đi Đà Nẵng đã được xác nhận.");
        sender.send(message);

        assertThat(sender.captured).isNotNull();
        ByteArrayOutputStream serialized = new ByteArrayOutputStream();
        sender.captured.writeTo(serialized);
        String raw = serialized.toString(StandardCharsets.UTF_8);
        assertThat(raw).as(raw).containsIgnoringCase("charset=UTF-8");

        MimeMessage reparsed = new MimeMessage(
                Session.getInstance(new Properties()),
                new ByteArrayInputStream(serialized.toByteArray()));

        assertThat(reparsed.getSubject()).isEqualTo("Xác nhận đặt tour Hành Trình");
        assertThat(reparsed.getContent())
                .isEqualTo("Chào bạn, chuyến đi Đà Nẵng đã được xác nhận.");
    }

    private static int smtpTimeoutMillis(Properties properties, String name) {
        String raw = properties.getProperty("spring.mail.properties.mail.smtp." + name);
        assertThat(raw).as(name).isNotNull();
        Matcher matcher = Pattern.compile(":([0-9]+)}").matcher(raw);
        assertThat(matcher.find()).as("default value in %s", raw).isTrue();
        return Integer.parseInt(matcher.group(1));
    }

    private static String htmlPart(MimeMessage message) throws Exception {
        Multipart parts = (Multipart) ((Multipart) message.getContent()).getBodyPart(0).getContent();
        return (String) parts.getBodyPart(1).getContent();
    }

    private static class CapturingMailSender extends JavaMailSenderImpl {

        private MimeMessage captured;

        @Override
        protected void doSend(MimeMessage[] mimeMessages, Object[] originalMessages) {
            this.captured = mimeMessages[0];
        }
    }
}
