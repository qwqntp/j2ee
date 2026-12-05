package com.j2ee.tour.messaging;

import com.j2ee.tour.service.BookingReminderEligibility;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class InAppStore {
    record ReminderTarget(String type, Long bookingId, Long recipientId, LocalDateTime referenceAt) {}
    private final JdbcTemplate jdbc;
    private final BookingReminderEligibility reminderEligibility;

    public InAppStore(JdbcTemplate jdbc, BookingReminderEligibility reminderEligibility) {
        this.jdbc = jdbc;
        this.reminderEligibility = reminderEligibility;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<UUID> claim(UUID lease) {
        return jdbc.query("""
                WITH candidates AS (
                  SELECT delivery_id FROM inapp_notification_outbox
                  WHERE (publish_status='PENDING' AND next_attempt_at<=now())
                     OR (publish_status='CLAIMED' AND claim_until<now())
                  ORDER BY created_at FOR UPDATE SKIP LOCKED LIMIT 10
                )
                UPDATE inapp_notification_outbox o SET publish_status='CLAIMED',claim_token=?,
                    claim_until=now()+interval '5 minutes',publish_attempts=publish_attempts+1
                FROM candidates c WHERE c.delivery_id=o.delivery_id RETURNING o.delivery_id
                """, (row, n) -> row.getObject(1, UUID.class), lease);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void published(UUID id, UUID lease) {
        jdbc.update("""
                UPDATE inapp_notification_outbox SET publish_status='PUBLISHED',published_at=now(),
                    claim_token=NULL,claim_until=NULL
                WHERE delivery_id=? AND claim_token=? AND publish_status='CLAIMED'
                """, id, lease);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reschedule(UUID id, UUID lease) {
        jdbc.update("""
                UPDATE inapp_notification_outbox SET publish_status='PENDING',
                  next_attempt_at=now()+(LEAST(300,10*power(2,LEAST(publish_attempts-1,5)))*interval '1 second'),
                  claim_token=NULL,claim_until=NULL
                WHERE delivery_id=? AND claim_token=? AND publish_status='CLAIMED'
                """, id, lease);
    }

    @Transactional
    public void consume(UUID id) {
        List<ReminderTarget> targets = jdbc.query("""
                SELECT event_type, resource_id, recipient_id, reminder_reference_at
                FROM inapp_notification_outbox WHERE delivery_id=?
                """, (row, n) -> new ReminderTarget(row.getString(1), row.getObject(2, Long.class),
                row.getLong(3), row.getObject(4, LocalDateTime.class)), id);
        if (targets.isEmpty()) return;
        ReminderTarget target = targets.get(0);
        if (isReminder(target.type()) && !reminderEligibility.isEligibleForInApp(
                target.type(), target.bookingId(), target.recipientId(), target.referenceAt())) return;
        jdbc.update("""
                INSERT INTO inapp_notifications(recipient_id,event_id,event_type,title,message,resource_type,resource_id,recipient_scope)
                SELECT o.recipient_id,o.event_id,o.event_type,o.title,o.message,o.resource_type,o.resource_id,o.recipient_scope
                FROM inapp_notification_outbox o WHERE o.delivery_id=?
                  AND (o.recipient_scope='OWNER' OR EXISTS (
                      SELECT 1 FROM accounts a JOIN account_roles r ON r.account_role_id=a.role_id
                      WHERE a.account_id=o.recipient_id AND a.status=1 AND r.role_name IN ('ROLE_ADMIN','ROLE_STAFF')))
                ON CONFLICT (event_id, recipient_id) DO NOTHING
                """, id);
    }

    private static boolean isReminder(String type) {
        return "PAYMENT_DEADLINE_REMINDER".equals(type) || "DEPARTURE_REMINDER".equals(type);
    }
}
