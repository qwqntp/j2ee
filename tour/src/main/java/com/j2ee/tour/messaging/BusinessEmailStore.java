package com.j2ee.tour.messaging;

import com.j2ee.tour.service.BookingReminderEligibility;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BusinessEmailStore {
    public record Delivery(String type, String recipient, String bookingCode, BigDecimal total,
                           Long bookingId, String tourName,
                           LocalDateTime departureStart, LocalDateTime departureEnd) {
        public Delivery(String type, String recipient, String bookingCode, BigDecimal total) {
            this(type, recipient, bookingCode, total, null, null, null, null);
        }
    }
    private record ReminderTarget(String type, Long bookingId, String recipient, LocalDateTime referenceAt) {}
    private final JdbcTemplate jdbc;
    private final BookingReminderEligibility reminderEligibility;

    public BusinessEmailStore(JdbcTemplate jdbc, BookingReminderEligibility reminderEligibility) {
        this.jdbc = jdbc;
        this.reminderEligibility = reminderEligibility;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<UUID> claim(UUID token) {
        return jdbc.query("""
                WITH candidates AS (
                  SELECT event_id FROM business_email_outbox
                  WHERE (publish_status = 'PENDING' AND next_attempt_at <= now())
                     OR (publish_status = 'CLAIMED' AND claim_until < now())
                  ORDER BY created_at
                  FOR UPDATE SKIP LOCKED LIMIT 10
                )
                UPDATE business_email_outbox o SET publish_status='CLAIMED', claim_token=?,
                    claim_until=now() + interval '5 minutes', publish_attempts=publish_attempts+1
                FROM candidates c WHERE o.event_id=c.event_id RETURNING o.event_id
                """, (row, n) -> row.getObject(1, UUID.class), token);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void published(UUID id, UUID token) {
        jdbc.update("""
                UPDATE business_email_outbox SET publish_status='PUBLISHED', published_at=now(),
                  claim_token=NULL, claim_until=NULL
                WHERE event_id=? AND claim_token=? AND publish_status='CLAIMED'
                """, id, token);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reschedule(UUID id, UUID token) {
        jdbc.update("""
                UPDATE business_email_outbox SET publish_status='PENDING',
                  next_attempt_at=now() + (LEAST(300, 10 * power(2, LEAST(publish_attempts-1, 5))) * interval '1 second'),
                  claim_token=NULL, claim_until=NULL
                WHERE event_id=? AND claim_token=? AND publish_status='CLAIMED'
                """, id, token);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Delivery beginDelivery(UUID id) {
        if (!isReminderEligible(id)) return null;
        int inserted = jdbc.update("""
                INSERT INTO business_email_delivery(event_id,status,attempts)
                SELECT event_id, 'SENDING', 1 FROM business_email_outbox WHERE event_id=?
                ON CONFLICT (event_id) DO NOTHING
                """, id);
        if (inserted == 0) return null;
        return jdbc.queryForObject("""
                SELECT o.event_type, o.recipient, o.booking_code, o.total_amount,
                       b.booking_id, t.tour_name, d.departure_start_date, d.departure_end_date
                FROM business_email_outbox o
                LEFT JOIN bookings b ON b.booking_code=o.booking_code
                LEFT JOIN tour_departures d ON d.departure_id=b.departure_id
                LEFT JOIN tours t ON t.tour_id=d.tour_id
                WHERE o.event_id=?
                """, (row, n) -> new Delivery(row.getString(1), row.getString(2),
                row.getString(3), row.getBigDecimal(4), row.getObject(5, Long.class),
                row.getString(6), row.getObject(7, LocalDateTime.class),
                row.getObject(8, LocalDateTime.class)), id);
    }

    @Transactional
    public boolean isReminderEligible(UUID id) {
        List<ReminderTarget> targets = jdbc.query("""
                SELECT event_type, booking_id, recipient, reminder_reference_at
                FROM business_email_outbox WHERE event_id=?
                """, (row, n) -> new ReminderTarget(row.getString(1), row.getObject(2, Long.class),
                row.getString(3), row.getObject(4, LocalDateTime.class)), id);
        if (targets.isEmpty()) return false;
        ReminderTarget target = targets.get(0);
        if (!"DEPARTURE_REMINDER".equals(target.type())) return true;
        return target.bookingId() != null
                && reminderEligibility.isEligibleForEmail(target.type(), target.bookingId(),
                target.recipient(), target.referenceAt());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void sent(UUID id) { status(id, "SENT"); }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void ambiguous(UUID id) { status(id, "AMBIGUOUS"); }

    private void status(UUID id, String value) {
        jdbc.update("""
                UPDATE business_email_delivery SET status=?, updated_at=now()
                WHERE event_id=? AND status='SENDING'
                """, value, id);
    }
}
