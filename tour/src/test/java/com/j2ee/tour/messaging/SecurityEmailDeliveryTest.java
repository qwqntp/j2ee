package com.j2ee.tour.messaging;

import com.j2ee.tour.service.EmailService;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityEmailDeliveryTest {
    @Test
    void tokenExpiringDuringSendingTransitionIsNotSent() {
        var jdbc = mock(JdbcTemplate.class);
        var mail = mock(EmailService.class);
        var store = mock(SecurityEmailStore.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        UUID id = UUID.randomUUID(), claim = UUID.randomUUID();
        var now = java.time.Instant.parse("2026-01-01T00:00:00Z");
        var current = new java.util.concurrent.atomic.AtomicReference<>(now);
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { throw new UnsupportedOperationException(); }
            @Override public java.time.Instant instant() { return current.get(); }
        };
        var row = new LockedSecurityEmailDelivery.Pending("PASSWORD_RESET", "user@example.invalid",
                cipher.encrypt(id, "synthetic-token"), java.time.LocalDateTime.ofInstant(now.plusSeconds(1), clock.getZone()));
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any())).thenReturn(List.of(row));
        when(store.markSending(id, claim)).thenAnswer(call -> {
            current.set(now.plusSeconds(2));
            return true;
        });
        when(jdbc.update(contains("status='STALE'"), eq(id), eq(claim))).thenReturn(1);
        new LockedSecurityEmailDelivery(jdbc, mail, cipher, clock, store).deliver(id, claim);
        verify(mail, never()).sendSecurityEmailNow(anyString(), anyString(), anyString());
        verify(jdbc).update(contains("status='STALE'"), eq(id), eq(claim));
        verify(jdbc).update(contains("DELETE FROM security_email_secrets"), eq(id));
    }
    @Test
    void expiredPreparationLeaseCannotReachSmtp() {
        var jdbc = mock(JdbcTemplate.class);
        var mail = mock(EmailService.class);
        var store = mock(SecurityEmailStore.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        UUID id = UUID.randomUUID(), claim = UUID.randomUUID();
        var row = new LockedSecurityEmailDelivery.Pending("PASSWORD_RESET", "user@example.invalid",
                cipher.encrypt(id, "synthetic-token"), java.time.LocalDateTime.now().plusDays(1));
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any())).thenReturn(List.of(row));
        when(store.markSending(id, claim)).thenReturn(false);
        assertThatThrownBy(() -> new LockedSecurityEmailDelivery(jdbc, mail, cipher, Clock.systemUTC(), store)
                .deliver(id, claim)).isInstanceOf(SecurityEmailPreSendException.class);
        verify(mail, never()).sendSecurityEmailNow(anyString(), anyString(), anyString());
    }
    private LockedSecurityEmailDelivery delivery(JdbcTemplate jdbc, EmailService mail,
                                                  SecurityTokenCipher cipher, Clock clock) {
        var store = mock(SecurityEmailStore.class);
        when(store.markSending(any(), any())).thenReturn(true);
        when(jdbc.update(contains("status='STALE'"), any(UUID.class), any(UUID.class))).thenReturn(1);
        return new LockedSecurityEmailDelivery(jdbc, mail, cipher, clock, store);
    }
    @Test
    void tokenExpiringDuringSmtpPreflightIsNotSent() {
        var jdbc = mock(JdbcTemplate.class);
        var mail = mock(EmailService.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        UUID id = UUID.randomUUID();
        var now = java.time.Instant.parse("2026-01-01T00:00:00Z");
        var current = new java.util.concurrent.atomic.AtomicReference<>(now);
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { throw new UnsupportedOperationException(); }
            @Override public java.time.Instant instant() { return current.get(); }
        };
        var row = new LockedSecurityEmailDelivery.Pending("PASSWORD_RESET", "user@example.invalid",
                cipher.encrypt(id, "secret-token"), java.time.LocalDateTime.ofInstant(now.plusSeconds(1), clock.getZone()));
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any())).thenReturn(List.of(row));
        when(mail.requireBusinessSender()).thenAnswer(call -> {
            current.set(now.plusSeconds(2));
            return null;
        });
        delivery(jdbc, mail, cipher, clock).deliver(id, UUID.randomUUID());
        verify(mail, never()).sendSecurityEmailNow(anyString(), anyString(), anyString());
        verify(jdbc).update(contains("status='STALE'"), eq(id), any());
    }
    @Test
    void passwordChangedNoticeUsesCurrentRecipientWithoutToken() {
        var jdbc = mock(JdbcTemplate.class);
        var mail = mock(EmailService.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        UUID id = UUID.randomUUID();
        when(jdbc.queryForObject(anyString(), eq(String.class), eq(id))).thenReturn("PASSWORD_CHANGED");
        when(jdbc.query(anyString(), any(RowMapper.class), eq(id))).thenReturn(List.of("user@example.invalid"));
        delivery(jdbc, mail, cipher, Clock.systemUTC()).deliver(id, UUID.randomUUID());
        verify(mail).sendSecurityEmailNow("PASSWORD_CHANGED", "user@example.invalid", null);
        verify(jdbc).update(contains("status='SENT'"), eq(id), any());
    }
    @Test
    void staleOrSupersededTokenIsNotSentAndSecretIsDeleted() {
        var jdbc = mock(JdbcTemplate.class);
        var mail = mock(EmailService.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        UUID id = UUID.randomUUID();
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any()))
                .thenReturn(List.of());
        delivery(jdbc, mail, cipher, Clock.systemUTC()).deliver(id, UUID.randomUUID());
        verifyNoInteractions(mail);
        verify(jdbc).update(contains("status='STALE'"), eq(id), any());
        verify(jdbc).update(contains("DELETE FROM security_email_secrets"), eq(id));
        verify(jdbc).query(contains("FOR UPDATE OF a,t"), any(RowMapper.class), eq(id), any());
    }

    @Test
    void validTokenUsesSynchronousTemplateAndMarksSent() {
        var jdbc = mock(JdbcTemplate.class);
        var mail = mock(EmailService.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        UUID id = UUID.randomUUID();
        var row = new LockedSecurityEmailDelivery.Pending("EMAIL_VERIFICATION", "user@example.invalid",
                cipher.encrypt(id, "secret-token"), java.time.LocalDateTime.now().plusDays(1));
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any())).thenReturn(List.of(row));
        delivery(jdbc, mail, cipher, Clock.systemUTC()).deliver(id, UUID.randomUUID());
        verify(mail).sendSecurityEmailNow("EMAIL_VERIFICATION", "user@example.invalid", "secret-token");
        verify(jdbc).update(contains("status='SENT'"), eq(id), any());
        verify(jdbc).update(contains("DELETE FROM security_email_secrets"), eq(id));
    }

    @Test
    void databaseErrorBeforeSmtpIsClassifiedForRetryWithoutLeakingCause() {
        var jdbc = mock(JdbcTemplate.class);
        var mail = mock(EmailService.class);
        var cipher = new SecurityTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any()))
                .thenThrow(new IllegalStateException("sensitive database detail"));
        assertThatThrownBy(() -> delivery(jdbc, mail, cipher, Clock.systemUTC())
                .deliver(UUID.randomUUID(), UUID.randomUUID())).isInstanceOf(SecurityEmailPreSendException.class).hasNoCause();
        verifyNoInteractions(mail);
    }
}
