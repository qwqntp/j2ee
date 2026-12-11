package com.j2ee.tour.messaging;

import com.j2ee.tour.service.RefreshTokenService;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes the delivery intent and separately protected secret in the caller's transaction. */
public class SecurityEmailOutbox {
    private final JdbcTemplate jdbc;
    private final SecurityTokenCipher cipher;

    public SecurityEmailOutbox(JdbcTemplate jdbc, SecurityTokenCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Long accountId, String recipient, String type, String token) {
        if (accountId == null || recipient == null || recipient.isBlank() || token == null
                || token.isBlank() || !Set.of("EMAIL_VERIFICATION", "PASSWORD_RESET",
                "EMAIL_CHANGE_PROOF", "EMAIL_CHANGE").contains(type)) {
            throw new IllegalArgumentException("Invalid security email intent");
        }
        UUID id = UUID.randomUUID();
        byte[] encrypted = cipher.encrypt(id, token);
        jdbc.update("""
                INSERT INTO security_email_outbox(event_id, account_id, recipient, event_type, token_hash)
                VALUES (?, ?, ?, ?, ?)
                """, id, accountId, recipient, type, RefreshTokenService.hash(token));
        jdbc.update("INSERT INTO security_email_secrets(event_id, ciphertext) VALUES (?, ?)", id, encrypted);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueuePasswordChanged(Long accountId, String recipient) {
        if (accountId == null || recipient == null || recipient.isBlank()) return;
        jdbc.update("""
                INSERT INTO security_email_outbox(event_id, account_id, recipient, event_type, token_hash)
                VALUES (?, ?, ?, 'PASSWORD_CHANGED', NULL)
                """, UUID.randomUUID(), accountId, recipient);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueEmailChanged(Long accountId, String recipient) {
        jdbc.update("""
                INSERT INTO security_email_outbox(event_id, account_id, recipient, event_type, token_hash)
                VALUES (?, ?, ?, 'EMAIL_CHANGED', NULL)
                """, UUID.randomUUID(), accountId, recipient);
    }
}
