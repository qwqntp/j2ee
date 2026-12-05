package com.j2ee.tour.messaging;

import com.j2ee.tour.service.EmailService;
import org.springframework.stereotype.Component;

@Component
public class BusinessEmailSender {
    private final EmailService mail;

    public BusinessEmailSender(EmailService mail) { this.mail = mail; }

    public void ensureAvailable() { mail.requireBusinessSender(); }

    public void send(BusinessEmailStore.Delivery delivery) {
        mail.sendBusinessEmail(delivery.type(), delivery.recipient(), delivery.bookingCode(),
                delivery.total(), delivery.bookingId(), delivery.tourName(),
                delivery.departureStart(), delivery.departureEnd());
    }
}
