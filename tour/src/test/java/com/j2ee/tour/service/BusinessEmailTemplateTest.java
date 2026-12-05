package com.j2ee.tour.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.mockito.ArgumentCaptor;

class BusinessEmailTemplateTest {
    @Test
    void createdBookingKeepsExistingTemplateAndSendsSynchronously() {
        JavaMailSender sender = mock(JavaMailSender.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        EmailService service = new EmailService(provider, "smtp.invalid", "sender@example.invalid", "https://example.invalid");
        service.sendBusinessEmail("BOOKING_CREATED", "guest@example.invalid", "BK-1", new BigDecimal("10.00"));
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        assertThat(message.getValue().getSubject()).isEqualTo("Booking confirmed - BK-1");
        assertThat(message.getValue().getText()).contains("Your booking BK-1 has been created.", "Total: 10.00");
    }

    @Test
    void smtpFailureIsNotSwallowedByBusinessEmailMethod() {
        JavaMailSender sender = mock(JavaMailSender.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        doThrow(new MailSendException("failed")).when(sender).send(any(SimpleMailMessage.class));
        EmailService service = new EmailService(provider, "smtp.invalid", "sender@example.invalid", "https://example.invalid");
        assertThatThrownBy(() -> service.sendBusinessEmail("BOOKING_CANCELLED", "guest@example.invalid", "BK-1", null))
                .isInstanceOf(MailSendException.class);
    }

    @Test
    void departureReminderUsesTheExistingSynchronousBusinessEmailSender() {
        JavaMailSender sender = mock(JavaMailSender.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        EmailService service = new EmailService(provider, "smtp.invalid", "sender@example.invalid",
                "https://example.invalid");

        service.sendBusinessEmail("DEPARTURE_REMINDER", "guest@example.invalid", "BK-2", null);

        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        assertThat(message.getValue().getSubject()).isEqualTo("Upcoming tour departure - BK-2");
        assertThat(message.getValue().getText()).contains("confirmed tour departure", "latest details");
    }
}
