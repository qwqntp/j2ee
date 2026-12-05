package com.j2ee.tour.messaging;

import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SecurityEmailOutboxTest {
    @Test
    void passwordChangedIntentContainsNoTokenOrEncryptedSecret() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        var outbox = new SecurityEmailOutbox(jdbc, cipher);
        outbox.enqueuePasswordChanged(42L, "guest@example.invalid");
        verify(jdbc).update(contains("INSERT INTO security_email_outbox"), any(UUID.class),
                eq(42L), eq("guest@example.invalid"));
        verifyNoMoreInteractions(jdbc);
        assertThat(SecurityEmailOutbox.class.getMethod("enqueuePasswordChanged", Long.class, String.class)
                .getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
    }
    @Test
    void storesOnlyCiphertextAndHashInTransaction() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        var outbox = new SecurityEmailOutbox(jdbc, cipher);
        outbox.enqueue(42L, "guest@example.invalid", "EMAIL_VERIFICATION", "synthetic-token");
        var id = ArgumentCaptor.forClass(UUID.class);
        var encrypted = ArgumentCaptor.forClass(byte[].class);
        verify(jdbc).update(contains("INSERT INTO security_email_outbox"), id.capture(),
                eq(42L), eq("guest@example.invalid"), eq("EMAIL_VERIFICATION"), any(String.class));
        verify(jdbc).update(contains("INSERT INTO security_email_secrets"), eq(id.getValue()), encrypted.capture());
        assertThat(cipher.decrypt(id.getValue(), encrypted.getValue())).isEqualTo("synthetic-token");
        var annotation = SecurityEmailOutbox.class.getMethod("enqueue", Long.class, String.class,
                String.class, String.class).getAnnotation(Transactional.class);
        assertThat(annotation.propagation()).isEqualTo(Propagation.MANDATORY);
    }
}
