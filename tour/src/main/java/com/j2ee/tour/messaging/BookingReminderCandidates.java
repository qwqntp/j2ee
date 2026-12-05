package com.j2ee.tour.messaging;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BookingReminderCandidates {
    private final JdbcTemplate jdbc;

    public BookingReminderCandidates(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Long> paymentCandidates(LocalDateTime createdAfter, LocalDateTime createdThrough,
                                        int batchSize) {
        return jdbc.query("""
                SELECT b.booking_id
                FROM bookings b
                WHERE b.booking_status='PENDING'
                  AND b.account_id IS NOT NULL
                  AND b.booking_created_at > ?
                  AND b.booking_created_at <= ?
                  AND COALESCE((SELECT SUM(p.payment_amount) FROM payments p
                                WHERE p.booking_id=b.booking_id AND p.payment_status='SUCCESS'), 0)
                      < b.booking_total_amount
                  AND NOT EXISTS (
                      SELECT 1 FROM payments p
                      WHERE p.booking_id=b.booking_id AND p.payment_status='PENDING'
                        AND p.payment_method='VNPAY' AND p.payment_provider_txn_id LIKE 'VNP%'
                  )
                  AND NOT EXISTS (
                      SELECT 1 FROM inapp_notification_outbox o
                      WHERE o.event_type='PAYMENT_DEADLINE_REMINDER'
                        AND o.resource_type='BOOKING' AND o.resource_id=b.booking_id
                  )
                ORDER BY b.booking_created_at, b.booking_id
                LIMIT ?
                """, (row, n) -> row.getLong(1), createdAfter, createdThrough, batchSize);
    }

    public List<Long> departureCandidates(LocalDateTime now, LocalDateTime dueBy, int batchSize) {
        return jdbc.query("""
                SELECT b.booking_id
                FROM bookings b
                JOIN tour_departures d ON d.departure_id=b.departure_id
                WHERE b.booking_status='CONFIRMED'
                  AND b.account_id IS NOT NULL
                  AND d.departure_status <> 'CANCELLED'
                  AND d.departure_start_date > ?
                  AND d.departure_start_date <= ?
                  AND NOT EXISTS (
                      SELECT 1 FROM inapp_notification_outbox o
                      WHERE o.event_type='DEPARTURE_REMINDER'
                        AND o.resource_type='BOOKING' AND o.resource_id=b.booking_id
                        AND o.reminder_reference_at=d.departure_start_date
                  )
                ORDER BY d.departure_start_date, b.booking_id
                LIMIT ?
                """, (row, n) -> row.getLong(1), now, dueBy, batchSize);
    }
}
