package com.j2ee.tour.messaging;

import com.j2ee.tour.model.Booking;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusinessEmailOutbox {
    private static final Set<String> TYPES = Set.of("BOOKING_CREATED", "PAYMENT_SUCCEEDED",
            "BOOKING_CONFIRMED", "BOOKING_CANCELLED", "BOOKING_EXPIRED");
    private final JdbcTemplate jdbc;
    private final InAppEventOutbox inapp;

    public BusinessEmailOutbox(JdbcTemplate jdbc, InAppEventOutbox inapp) {
        this.jdbc = jdbc;
        this.inapp = inapp;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Booking booking, String type) {
        if (!TYPES.contains(type)) throw new IllegalArgumentException("Unsupported business email");
        if (booking.getBookingId() == null) throw new IllegalArgumentException("Booking ID is required");
        String key = type + ":" + booking.getBookingId();
        inapp.enqueueBooking(booking, type, key);
        insert(booking, type, key, booking.getBookingTotalAmount(), null, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueRescheduled(Booking booking) {
        if (booking.getBookingId() == null) throw new IllegalArgumentException("Booking ID is required");
        String key = "DEPARTURE_RESCHEDULED:" + UUID.randomUUID();
        inapp.enqueueBooking(booking, "DEPARTURE_RESCHEDULED", key);
        insert(booking, "DEPARTURE_RESCHEDULED", key, booking.getBookingTotalAmount(), null, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueDepartureReminder(Booking booking, LocalDateTime departureStartDate) {
        if (booking.getBookingId() == null || departureStartDate == null) {
            throw new IllegalArgumentException("Booking and departure date are required");
        }
        String key = "DEPARTURE_REMINDER:" + booking.getBookingId() + ":" + departureStartDate;
        inapp.enqueueBooking(booking, "DEPARTURE_REMINDER", key, departureStartDate);
        insert(booking, "DEPARTURE_REMINDER", key, booking.getBookingTotalAmount(),
                booking.getBookingId(), departureStartDate);
    }

    private void insert(Booking booking, String type, String key, BigDecimal amount,
                        Long reminderBookingId, LocalDateTime reminderReferenceAt) {
        if (booking.getAccount() == null || booking.getAccount().getAccountEmail() == null
                || booking.getAccount().getAccountEmail().isBlank()) return;
        if (reminderBookingId == null) {
            jdbc.update("""
                    INSERT INTO business_email_outbox
                    (event_id, event_key, event_type, recipient, booking_code, total_amount)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT (event_key) DO NOTHING
                    """, UUID.randomUUID(), key, type,
                    booking.getAccount().getAccountEmail(), booking.getBookingCode(), amount);
        } else {
            jdbc.update("""
                    INSERT INTO business_email_outbox
                    (event_id, event_key, event_type, recipient, booking_code, total_amount,
                     booking_id, reminder_reference_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (event_key) DO NOTHING
                    """, UUID.randomUUID(), key, type,
                    booking.getAccount().getAccountEmail(), booking.getBookingCode(),
                    amount, reminderBookingId, reminderReferenceAt);
        }
    }
}
