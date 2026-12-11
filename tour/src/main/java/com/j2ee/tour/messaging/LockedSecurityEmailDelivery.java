package com.j2ee.tour.messaging;

import com.j2ee.tour.service.EmailService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Locks the authoritative token and account through the SMTP attempt. */
public class LockedSecurityEmailDelivery implements SecurityEmailDelivery {
    record Pending(String type, String recipient, byte[] ciphertext, LocalDateTime expiresAt) {}
    private final JdbcTemplate jdbc;
    private final EmailService mail;
    private final SecurityTokenCipher cipher;
    private final Clock clock;
    private final SecurityEmailStore store;

    public LockedSecurityEmailDelivery(JdbcTemplate jdbc, EmailService mail, SecurityTokenCipher cipher,
                                       Clock clock, SecurityEmailStore store) {
        this.jdbc = jdbc;
        this.mail = mail;
        this.cipher = cipher;
        this.clock = clock;
        this.store = store;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deliver(UUID id, UUID claim) {
        Pending item;
        String rawToken;
        try {
            jdbc.queryForObject("""
                    SELECT a.account_id FROM accounts a JOIN security_email_outbox o
                    ON o.account_id=a.account_id WHERE o.event_id=? FOR UPDATE OF a
                    """, Long.class, id);
            String type = jdbc.queryForObject("SELECT event_type FROM security_email_outbox WHERE event_id=?",
                    String.class, id);
            if ("EMAIL_CHANGED".equals(type)) {
                var recipients = jdbc.query("""
                        SELECT o.recipient FROM security_email_outbox o
                        JOIN accounts a ON a.account_id=o.account_id
                        WHERE o.event_id=? FOR UPDATE OF a
                        """, (row, n) -> row.getString(1), id);
                if (recipients.isEmpty()) {
                    markStale(id, claim);
                    return;
                }
                item = new Pending(type, recipients.getFirst(), null, null);
                rawToken = null;
                mail.requireBusinessSender();
            } else if ("PASSWORD_CHANGED".equals(type)) {
                var recipients = jdbc.query("""
                        SELECT o.recipient FROM security_email_outbox o
                        JOIN accounts a ON a.account_id=o.account_id
                        WHERE o.event_id=? AND lower(a.account_email)=lower(o.recipient)
                        FOR UPDATE OF a
                        """, (row, n) -> row.getString(1), id);
                if (recipients.isEmpty()) {
                    markStale(id, claim);
                    return;
                }
                item = new Pending(type, recipients.getFirst(), null, null);
                rawToken = null;
                mail.requireBusinessSender();
            } else {
                var valid = jdbc.query("""
                SELECT o.event_type,o.recipient,s.ciphertext,t.expires_at
                FROM security_email_outbox o
                JOIN security_email_secrets s ON s.event_id=o.event_id
                JOIN accounts a ON a.account_id=o.account_id
                JOIN auth_tokens t ON t.account_id=o.account_id AND t.token_hash=o.token_hash
                    AND t.token_type=o.event_type
                WHERE o.event_id=? AND t.used_at IS NULL AND t.expires_at>?
                    AND ((o.event_type = 'EMAIL_CHANGE' AND lower(a.pending_email)=lower(o.recipient))
                      OR (o.event_type <> 'EMAIL_CHANGE' AND lower(a.account_email)=lower(o.recipient)))
                    AND (o.event_type <> 'EMAIL_VERIFICATION' OR a.email_verified=0)
                FOR UPDATE OF a,t
                """, (row, n) -> new Pending(row.getString(1), row.getString(2), row.getBytes(3),
                        row.getTimestamp(4).toLocalDateTime()),
                id, LocalDateTime.now(clock));
                if (valid.isEmpty() || !valid.getFirst().expiresAt().isAfter(LocalDateTime.now(clock))) {
                    markStale(id, claim);
                    jdbc.update("DELETE FROM security_email_secrets WHERE event_id=?", id);
                    return;
                }
                item = valid.getFirst();
                rawToken = cipher.decrypt(id, item.ciphertext());
                mail.requireBusinessSender();
                if (!item.expiresAt().isAfter(LocalDateTime.now(clock))) {
                    markStale(id, claim);
                    jdbc.update("DELETE FROM security_email_secrets WHERE event_id=?", id);
                    return;
                }
            }
        } catch (RuntimeException ignored) {
            throw new SecurityEmailPreSendException();
        }
        try {
            if (!store.markSending(id, claim)) throw new SecurityEmailPreSendException();
        } catch (RuntimeException ignored) {
            throw new SecurityEmailPreSendException();
        }
        if (item.expiresAt() != null && !item.expiresAt().isAfter(LocalDateTime.now(clock))) {
            int updated = jdbc.update("""
                    UPDATE security_email_delivery SET status='STALE',updated_at=now()
                    WHERE event_id=? AND status='SENDING' AND claim_token=?
                    """, id, claim);
            if (updated != 1) throw new IllegalStateException("Security email delivery state changed");
            jdbc.update("DELETE FROM security_email_secrets WHERE event_id=?", id);
            return;
        }
        // Any failure from this point onward may follow an accepted SMTP message.
        mail.sendSecurityEmailNow(item.type(), item.recipient(), rawToken);
        jdbc.update("UPDATE security_email_delivery SET status='SENT',updated_at=now() WHERE event_id=? AND status='SENDING' AND claim_token=?", id, claim);
        jdbc.update("DELETE FROM security_email_secrets WHERE event_id=?", id);
    }

    private void markStale(UUID id, UUID claim) {
        if (jdbc.update("UPDATE security_email_delivery SET status='STALE',updated_at=now() WHERE event_id=? AND status='PREPARING' AND claim_token=?", id, claim) != 1) {
            throw new SecurityEmailPreSendException();
        }
    }
}
