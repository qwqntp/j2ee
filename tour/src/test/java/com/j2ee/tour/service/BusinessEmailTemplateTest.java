package com.j2ee.tour.service;

import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BusinessEmailTemplateTest {
    @Test
    void createdBookingIncludesEscapedDetailsFormattedVndAndPlainTextAlternative() throws Exception {
        CapturingMailSender sender = new CapturingMailSender();
        EmailService service = service(sender);

        service.sendBusinessEmail("BOOKING_CREATED", "guest@example.invalid", "BK<&>",
                new BigDecimal("1250000.00"), 42L, "Ha Long <Sunset> & \"Bay\"",
                LocalDateTime.of(2026, 12, 6, 9, 0), LocalDateTime.of(2026, 12, 8, 17, 30));

        MimeMessage message = sender.sent.getFirst();
        String[] parts = emailParts(message);
        assertThat(message.getSubject()).isEqualTo("Booking received - BK<&>");
        assertThat(parts[0]).contains("Booking reference: BK<&>", "Tour: Ha Long <Sunset> & \"Bay\"",
                "6 Dec 2026 at 09:00", "Status: Pending", "Booking total: 1.250.000 ₫",
                "https://example.invalid/account/bookings/42");
        assertThat(parts[1]).contains("Hành Trình", "Booking received", "BK&lt;&amp;&gt;",
                "Ha Long &lt;Sunset&gt; &amp; &quot;Bay&quot;", "Status", "Pending",
                "1.250.000 ₫", "https://example.invalid/account/bookings/42",
                "max-width:600px", "role=\"presentation\"");
        assertThat(parts[1]).doesNotContain("Ha Long <Sunset>", "BK<&>");
        int totalRow = parts[1].indexOf("Booking total");
        assertThat(parts[1].indexOf("</table>", totalRow)).isGreaterThan(totalRow);
    }

    @Test
    void smtpFailureIsNotSwallowedByBusinessEmailMethod() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenAnswer(invocation -> new JavaMailSenderImpl().createMimeMessage());
        doThrow(new MailSendException("failed")).when(sender).send(any(MimeMessage.class));
        EmailService service = service(sender);

        assertThatThrownBy(() -> service.sendBusinessEmail("BOOKING_CANCELLED", "guest@example.invalid",
                "BK-1", null, 1L, null, null, null))
                .isInstanceOf(MailSendException.class);
    }

    @Test
    void allBusinessEmailTypesGenerateLocalSyntheticHtmlPreviews() throws Exception {
        CapturingMailSender sender = new CapturingMailSender();
        EmailService service = service(sender);
        List<String> types = List.of("BOOKING_CREATED", "PAYMENT_SUCCEEDED", "BOOKING_CONFIRMED",
                "BOOKING_CANCELLED", "BOOKING_EXPIRED", "DEPARTURE_RESCHEDULED", "DEPARTURE_REMINDER");
        Path previewDirectory = Path.of("target", "email-previews");
        Files.createDirectories(previewDirectory);
        sender.sent.clear();

        for (String type : types) {
            service.sendBusinessEmail(type, "traveler@example.invalid", "BK-PREVIEW-2042",
                    new BigDecimal("1250000.00"), 42L, "Ha Long Bay",
                    LocalDateTime.of(2026, 12, 6, 9, 0), LocalDateTime.of(2026, 12, 8, 17, 30));
            String html = emailParts(sender.sent.getLast())[1];
            String fileName = type.toLowerCase(java.util.Locale.ROOT).replace('_', '-') + ".html";
            Files.writeString(previewDirectory.resolve(fileName), html);
            assertThat(html).contains("Hành Trình", "BK-PREVIEW-2042", "Ha Long Bay",
                    "1.250.000 ₫", "View booking");
            if ("PAYMENT_SUCCEEDED".equals(type)) assertThat(html).contains("Amount paid");
        }

        assertThat(previewDirectory.resolve("departure-reminder.html")).exists();
    }

    private static EmailService service(JavaMailSender sender) {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        return new EmailService(provider, "smtp.invalid", "sender@example.invalid",
                "https://example.invalid");
    }

    private static String[] emailParts(MimeMessage message) throws Exception {
        Multipart mixed = (Multipart) message.getContent();
        Multipart alternative = (Multipart) mixed.getBodyPart(0).getContent();
        return new String[] {
                (String) alternative.getBodyPart(0).getContent(),
                (String) alternative.getBodyPart(1).getContent()
        };
    }

    private static final class CapturingMailSender extends JavaMailSenderImpl {
        private final List<MimeMessage> sent = new ArrayList<>();

        @Override
        protected void doSend(MimeMessage[] messages, Object[] originalMessages) {
            sent.addAll(List.of(messages));
        }
    }
}
