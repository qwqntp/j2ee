package com.j2ee.tour.service;

import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AuthToken;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AuthTokenRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class FreshEmailChangeDeliveryTest {
    @Test
    void oldPasswordResetRecipientIsNotSentAfterEmailChanges() {
        var accounts = mock(AccountRepository.class);
        var tokens = mock(AuthTokenRepository.class);
        var mail = mock(EmailService.class);
        var account = new Account();
        account.setAccountEmail("new@example.com");
        when(accounts.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
        new FreshEmailChangeDelivery(accounts, tokens, mail, Clock.systemUTC())
                .send(1L, "old@example.com", AuthTokenService.PASSWORD_RESET, "raw");
        verifyNoInteractions(tokens, mail);
    }

    @Test
    void alreadyVerifiedEmailDoesNotReceiveOldVerificationNotice() {
        var accounts = mock(AccountRepository.class);
        var tokens = mock(AuthTokenRepository.class);
        var mail = mock(EmailService.class);
        var account = new Account();
        account.setAccountEmail("old@example.com");
        account.setEmailVerified(1);
        when(accounts.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
        new FreshEmailChangeDelivery(accounts, tokens, mail, Clock.systemUTC())
                .send(1L, "old@example.com", AuthTokenService.EMAIL_VERIFICATION, "raw");
        verifyNoInteractions(tokens, mail);
    }

    @Test
    void expiredTokenIsNotSent() {
        var accounts = mock(AccountRepository.class);
        var tokens = mock(AuthTokenRepository.class);
        var mail = mock(EmailService.class);
        var clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        var account = new Account();
        account.setAccountId(1L);
        account.setPendingEmail("new@example.com");
        var token = new AuthToken();
        token.setAccount(account);
        token.setExpiresAt(LocalDateTime.of(2025, 12, 31, 23, 59));
        when(accounts.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(tokens.findForUpdate(RefreshTokenService.hash("raw"), AuthTokenService.EMAIL_CHANGE))
                .thenReturn(Optional.of(token));
        new FreshEmailChangeDelivery(accounts, tokens, mail, clock)
                .send(1L, "new@example.com", AuthTokenService.EMAIL_CHANGE, "raw");
        verifyNoInteractions(mail);
    }

    @Test
    void supersededAddressIsNotSent() {
        var accounts = mock(AccountRepository.class);
        var tokens = mock(AuthTokenRepository.class);
        var mail = mock(EmailService.class);
        var account = new Account();
        account.setPendingEmail("other@example.com");
        when(accounts.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
        new FreshEmailChangeDelivery(accounts, tokens, mail, Clock.systemUTC())
                .send(1L, "new@example.com", AuthTokenService.EMAIL_CHANGE, "raw");
        verifyNoInteractions(tokens, mail);
    }
}
