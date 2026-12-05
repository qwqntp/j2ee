package com.j2ee.tour.messaging;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Separate security relay state: business backlog cannot consume its claim slots. */
public class SecurityEmailStore {
    public enum Claim { ACQUIRED, BUSY, COMPLETE }
    private final JdbcTemplate jdbc;

    public SecurityEmailStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void requeueExpiredPreparations() {
        jdbc.update("""
                UPDATE security_email_outbox o SET publish_status='PENDING', next_attempt_at=now()
                FROM security_email_delivery d
                WHERE d.event_id=o.event_id AND d.status='PREPARING' AND d.claim_until<now()
                    AND o.publish_status='PUBLISHED'
                """);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<UUID> claim(UUID token) {
        return jdbc.query("""
                WITH candidates AS (
                  SELECT event_id FROM security_email_outbox
                  WHERE (publish_status='PENDING' AND next_attempt_at<=now())
                     OR (publish_status='CLAIMED' AND claim_until<now())
                  ORDER BY created_at FOR UPDATE SKIP LOCKED LIMIT 10
                )
                UPDATE security_email_outbox o SET publish_status='CLAIMED', claim_token=?,
                    claim_until=now()+interval '5 minutes', publish_attempts=publish_attempts+1
                FROM candidates c WHERE o.event_id=c.event_id RETURNING o.event_id
                """, (row, n) -> row.getObject(1, UUID.class), token);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void published(UUID id, UUID token) {
        jdbc.update("""
                UPDATE security_email_outbox SET publish_status='PUBLISHED', published_at=now(),
                    claim_token=NULL, claim_until=NULL
                WHERE event_id=? AND claim_token=? AND publish_status='CLAIMED'
                """, id, token);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reschedule(UUID id, UUID token) {
        jdbc.update("""
                UPDATE security_email_outbox SET publish_status='PENDING',
                    next_attempt_at=now()+(LEAST(300,10*power(2,LEAST(publish_attempts-1,5)))*interval '1 second'),
                    claim_token=NULL, claim_until=NULL
                WHERE event_id=? AND claim_token=? AND publish_status='CLAIMED'
                """, id, token);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Claim beginPreparation(UUID id, UUID token) {
        int changed = jdbc.update("""
                INSERT INTO security_email_delivery(event_id,status,claim_token,claim_until)
                SELECT event_id,'PREPARING',?,now()+interval '30 seconds'
                FROM security_email_outbox WHERE event_id=?
                ON CONFLICT(event_id) DO UPDATE SET status='PREPARING',claim_token=EXCLUDED.claim_token,
                    claim_until=EXCLUDED.claim_until,updated_at=now()
                WHERE security_email_delivery.status='PREPARING'
                    AND security_email_delivery.claim_until<now()
                """, token, id);
        if (changed == 1) return Claim.ACQUIRED;
        var statuses = jdbc.query("SELECT status FROM security_email_delivery WHERE event_id=?",
                (row, n) -> row.getString(1), id);
        return statuses.isEmpty() || "PREPARING".equals(statuses.getFirst()) ? Claim.BUSY : Claim.COMPLETE;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void releasePreparation(UUID id, UUID token) {
        jdbc.update("DELETE FROM security_email_delivery WHERE event_id=? AND status='PREPARING' AND claim_token=?",
                id, token);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markSending(UUID id, UUID token) {
        return jdbc.update("""
                UPDATE security_email_delivery SET status='SENDING',updated_at=now()
                WHERE event_id=? AND status='PREPARING' AND claim_token=? AND claim_until>now()
                """, id, token) == 1;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void ambiguous(UUID id, UUID token) {
        jdbc.update("""
                UPDATE security_email_delivery SET status='AMBIGUOUS', updated_at=now()
                WHERE event_id=? AND status='SENDING' AND claim_token=?
                """, id, token);
    }
}
