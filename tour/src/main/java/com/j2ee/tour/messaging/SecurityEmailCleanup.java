package com.j2ee.tour.messaging;

import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deletes terminal or no-longer-usable token ciphertext in bounded batches. */
public class SecurityEmailCleanup {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public SecurityEmailCleanup(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.rabbitmq.security-cleanup-ms:3600000}",
            scheduler = "securityEmailRelayScheduler")
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void cleanup() {
        jdbc.update("""
                WITH candidates AS (
                  SELECT s.event_id FROM security_email_secrets s
                  JOIN security_email_outbox o ON o.event_id=s.event_id
                  WHERE NOT EXISTS (SELECT 1 FROM security_email_delivery d
                                    WHERE d.event_id=s.event_id AND d.status='SENDING')
                    AND (EXISTS (SELECT 1 FROM security_email_delivery d
                                 WHERE d.event_id=s.event_id AND d.status IN ('SENT','STALE'))
                         OR NOT EXISTS (SELECT 1 FROM auth_tokens t
                                        WHERE t.account_id=o.account_id AND t.token_type=o.event_type
                                          AND t.token_hash=o.token_hash AND t.used_at IS NULL
                                          AND t.expires_at>?))
                  ORDER BY o.created_at LIMIT 100 FOR UPDATE OF s SKIP LOCKED
                )
                DELETE FROM security_email_secrets s USING candidates c WHERE s.event_id=c.event_id
                """, LocalDateTime.now(clock));
    }
}
