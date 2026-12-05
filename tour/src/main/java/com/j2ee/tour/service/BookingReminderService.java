package com.j2ee.tour.service;

import com.j2ee.tour.messaging.BusinessEmailOutbox;
import com.j2ee.tour.messaging.InAppEventOutbox;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingReminderService {
    private final BookingReminderEligibility eligibility;
    private final InAppEventOutbox inApp;
    private final BusinessEmailOutbox email;

    public BookingReminderService(BookingReminderEligibility eligibility, InAppEventOutbox inApp,
                                  BusinessEmailOutbox email) {
        this.eligibility = eligibility;
        this.inApp = inApp;
        this.email = email;
    }

    @Transactional
    public boolean schedulePaymentReminder(Long bookingId) {
        return eligibility.findEligiblePaymentBooking(bookingId)
                .map(booking -> {
                    inApp.enqueueBooking(booking, "PAYMENT_DEADLINE_REMINDER",
                            "PAYMENT_DEADLINE_REMINDER:" + bookingId);
                    return true;
                }).orElse(false);
    }

    @Transactional
    public boolean scheduleDepartureReminder(Long bookingId) {
        return eligibility.findEligibleDepartureBooking(bookingId)
                .map(booking -> {
                    email.enqueueDepartureReminder(booking, booking.getDeparture().getDepartureStartDate());
                    return true;
                }).orElse(false);
    }
}
