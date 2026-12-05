package com.j2ee.tour.messaging;

import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Account;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InAppEventOutbox {
    private static final Set<String> OPERATOR_EVENTS = Set.of(
            "BOOKING_CREATED", "PAYMENT_SUCCEEDED", "BOOKING_CANCELLED", "DEPARTURE_RESCHEDULED");
    private final JdbcTemplate jdbc;

    public InAppEventOutbox(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueBooking(Booking booking, String type, String eventKey) {
        enqueueBooking(booking, type, eventKey, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueBooking(Booking booking, String type, String eventKey, LocalDateTime reminderReferenceAt) {
        if (booking.getBookingId() == null) throw new IllegalArgumentException("Booking ID required");
        String title = switch (type) {
            case "BOOKING_CREATED" -> "Booking created";
            case "PAYMENT_SUCCEEDED" -> "Payment received";
            case "PAYMENT_FAILED" -> "Payment unsuccessful";
            case "BOOKING_CONFIRMED" -> "Booking confirmed";
            case "BOOKING_CANCELLED" -> "Booking cancelled";
            case "BOOKING_EXPIRED" -> "Booking expired";
            case "DEPARTURE_RESCHEDULED" -> "Departure rescheduled";
            case "PAYMENT_DEADLINE_REMINDER" -> "Payment due soon";
            case "DEPARTURE_REMINDER" -> "Upcoming tour departure";
            default -> throw new IllegalArgumentException("Unsupported notification event");
        };
        var recipients = new LinkedHashSet<Long>();
        if (booking.getAccount() != null && booking.getAccount().getAccountId() != null) {
            recipients.add(booking.getAccount().getAccountId());
        }
        if (OPERATOR_EVENTS.contains(type)) {
            recipients.addAll(jdbc.query("""
                    SELECT a.account_id FROM accounts a
                    JOIN account_roles r ON r.account_role_id=a.role_id
                    WHERE a.status=1 AND r.role_name IN ('ROLE_ADMIN','ROLE_STAFF')
                    """, (row, n) -> row.getLong(1)));
        }
        UUID eventId = UUID.randomUUID();
        Long ownerId = booking.getAccount() == null ? null : booking.getAccount().getAccountId();
        for (Long recipient : recipients) {
            Object[] values = {UUID.randomUUID(), eventId, eventKey, recipient, type, title,
                    notificationMessage(type), "BOOKING", booking.getBookingId(),
                    recipient.equals(ownerId) ? "OWNER" : "OPERATOR"};
            if (reminderReferenceAt == null) {
                jdbc.update("""
                        INSERT INTO inapp_notification_outbox
                        (delivery_id,event_id,event_key,recipient_id,event_type,title,message,resource_type,resource_id,
                         recipient_scope)
                        VALUES (?,?,?,?,?,?,?,?,?,?)
                        ON CONFLICT (event_key, recipient_id) DO NOTHING
                        """, values);
            } else {
                jdbc.update("""
                        INSERT INTO inapp_notification_outbox
                        (delivery_id,event_id,event_key,recipient_id,event_type,title,message,resource_type,resource_id,
                         recipient_scope,reminder_reference_at)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?)
                        ON CONFLICT (event_key, recipient_id) DO NOTHING
                        """, append(values, reminderReferenceAt));
            }
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueuePasswordChanged(Account account) {
        if (account.getAccountId() == null || account.getTokenVersion() == null) {
            throw new IllegalArgumentException("Account and token version required");
        }
        jdbc.update("""
                INSERT INTO inapp_notification_outbox
                (delivery_id,event_id,event_key,recipient_id,event_type,title,message,resource_type,resource_id,recipient_scope)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT (event_key, recipient_id) DO NOTHING
                """, UUID.randomUUID(), UUID.randomUUID(),
                "PASSWORD_CHANGED:" + account.getAccountId() + ":" + account.getTokenVersion(),
                account.getAccountId(), "PASSWORD_CHANGED", "Password changed",
                "Your password was changed. Contact support if this was not you.",
                "ACCOUNT", account.getAccountId(), "OWNER");
    }

    private static String notificationMessage(String type) {
        return switch (type) {
            case "BOOKING_CREATED" -> "Booking created.";
            case "PAYMENT_SUCCEEDED" -> "Payment received.";
            case "PAYMENT_FAILED" -> "Payment unsuccessful.";
            case "BOOKING_CONFIRMED" -> "Booking confirmed.";
            case "BOOKING_CANCELLED" -> "Booking cancelled.";
            case "BOOKING_EXPIRED" -> "Booking expired.";
            case "DEPARTURE_RESCHEDULED" -> "Departure rescheduled.";
            case "PAYMENT_DEADLINE_REMINDER" -> "Your booking payment deadline is approaching.";
            case "DEPARTURE_REMINDER" -> "Your confirmed tour departure is coming up. Review your booking for details.";
            default -> throw new IllegalArgumentException("Unsupported notification event");
        };
    }

    private static Object[] append(Object[] values, Object value) {
        Object[] result = java.util.Arrays.copyOf(values, values.length + 1);
        result[values.length] = value;
        return result;
    }
}
