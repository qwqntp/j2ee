package com.j2ee.tour.messaging;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BusinessEmailStore {
    public record Delivery(String type, String recipient, String bookingCode, BigDecimal total) {}
    private final JdbcTemplate jdbc;

    public BusinessEmailStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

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
        int inserted = jdbc.update("""
                INSERT INTO business_email_delivery(event_id,status,attempts)
                SELECT event_id, 'SENDING', 1 FROM business_email_outbox WHERE event_id=?
                ON CONFLICT (event_id) DO NOTHING
                """, id);
        if (inserted == 0) return null;
        return jdbc.queryForObject("""
                SELECT event_type, recipient, booking_code, total_amount
                FROM business_email_outbox WHERE event_id=?
                """, (row, n) -> new Delivery(row.getString(1), row.getString(2),
                row.getString(3), row.getBigDecimal(4)), id);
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
