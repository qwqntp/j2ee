package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AuthToken;
import com.j2ee.tour.repository.AuthTokenRepository;
import com.j2ee.tour.repository.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthTokenServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 7, 10, 0);
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-11-07T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));

    private AuthTokenRepository repository;
    private AuthTokenService service;
    private Account account;
    private AccountRepository accounts;

    @BeforeEach
    void setUp() {
        repository = mock(AuthTokenRepository.class);
        accounts = mock(AccountRepository.class);
        service = new AuthTokenService(repository, accounts, CLOCK,
                Duration.ofMinutes(30), Duration.ofDays(2));
        account = new Account();
        account.setAccountId(1L);
        account.setUsername("user01");
        account.setAccountEmail("user01@example.com");
        org.mockito.Mockito.lenient().when(accounts.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
        org.mockito.Mockito.lenient().when(repository.findAccountId(
                RefreshTokenService.hash("raw-token"), AuthTokenService.PASSWORD_RESET))
                .thenReturn(Optional.of(1L));
    }

    @Test
    void emailChangeTokensAreShortLivedAndStoredHashed() {
        when(repository.save(any(AuthToken.class))).thenAnswer(call -> call.getArgument(0));
        String proof = service.issue(account, AuthTokenService.EMAIL_CHANGE_PROOF);
        String verification = service.issue(account, AuthTokenService.EMAIL_CHANGE);
        ArgumentCaptor<AuthToken> captor = ArgumentCaptor.forClass(AuthToken.class);
        verify(repository, org.mockito.Mockito.times(2)).save(captor.capture());
        assertEquals(NOW.plusMinutes(10), captor.getAllValues().get(0).getExpiresAt());
        assertEquals(NOW.plusMinutes(30), captor.getAllValues().get(1).getExpiresAt());
        assertEquals(RefreshTokenService.hash(proof), captor.getAllValues().get(0).getTokenHash());
        assertEquals(RefreshTokenService.hash(verification), captor.getAllValues().get(1).getTokenHash());
    }

    @Test
    void expiredOrUsedEmailChangeProofIsRejected() {
        String hash = RefreshTokenService.hash("proof");
        when(repository.findAccountId(hash, AuthTokenService.EMAIL_CHANGE_PROOF)).thenReturn(Optional.of(1L));
        AuthToken expired = token(NOW.minusSeconds(1), null);
        AuthToken used = token(NOW.plusMinutes(1), NOW.minusSeconds(1));
        when(repository.findForUpdate(hash, AuthTokenService.EMAIL_CHANGE_PROOF))
                .thenReturn(Optional.of(expired), Optional.of(used));
        assertThrows(ApiException.class, () -> service.consume("proof", AuthTokenService.EMAIL_CHANGE_PROOF));
        assertThrows(ApiException.class, () -> service.consume("proof", AuthTokenService.EMAIL_CHANGE_PROOF));
    }

    @Test
    void issueStoresHashAndExpiryNotRawToken() {
        when(repository.save(any(AuthToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        String raw = service.issue(account, AuthTokenService.PASSWORD_RESET);

        ArgumentCaptor<AuthToken> captor = ArgumentCaptor.forClass(AuthToken.class);
        verify(repository).save(captor.capture());
        AuthToken saved = captor.getValue();
        assertNotEquals(raw, saved.getTokenHash());
        assertEquals(RefreshTokenService.hash(raw), saved.getTokenHash());
        assertEquals(NOW.plusMinutes(30), saved.getExpiresAt());
        assertEquals("PASSWORD_RESET", saved.getTokenType());
    }

    @Test
    void locksAccountBeforeLockingRecoveryToken() {
        String hash = RefreshTokenService.hash("raw-token");
        AuthToken token = token(NOW.plusMinutes(10), null);
        when(repository.findForUpdate(hash, AuthTokenService.PASSWORD_RESET)).thenReturn(Optional.of(token));
        when(repository.save(token)).thenReturn(token);
        service.consume("raw-token", AuthTokenService.PASSWORD_RESET);
        var order = org.mockito.Mockito.inOrder(accounts, repository);
        order.verify(repository).findAccountId(hash, AuthTokenService.PASSWORD_RESET);
        order.verify(accounts).findByIdForUpdate(1L);
        order.verify(repository).findForUpdate(hash, AuthTokenService.PASSWORD_RESET);
    }

    @Test
    void consumeMarksUnusedTokenAsUsed() {
        AuthToken token = token(NOW.plusMinutes(10), null);
        when(repository.findForUpdate(
                RefreshTokenService.hash("raw-token"), AuthTokenService.PASSWORD_RESET))
                .thenReturn(Optional.of(token));
        when(repository.save(token)).thenReturn(token);

        AuthToken consumed = service.consume("raw-token", AuthTokenService.PASSWORD_RESET);

        assertEquals(NOW, consumed.getUsedAt());
    }

    @Test
    void consumeRejectsReusedToken() {
        AuthToken token = token(NOW.plusMinutes(10), NOW.minusMinutes(1));
        when(repository.findForUpdate(
                RefreshTokenService.hash("raw-token"), AuthTokenService.PASSWORD_RESET))
                .thenReturn(Optional.of(token));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.consume("raw-token", AuthTokenService.PASSWORD_RESET));

        assertEquals("Invalid or expired token", exception.getMessage());
    }

    @Test
    void consumeRejectsExpiredToken() {
        AuthToken token = token(NOW.minusMinutes(1), null);
        when(repository.findForUpdate(
                RefreshTokenService.hash("raw-token"), AuthTokenService.PASSWORD_RESET))
                .thenReturn(Optional.of(token));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.consume("raw-token", AuthTokenService.PASSWORD_RESET));

        assertEquals("Invalid or expired token", exception.getMessage());
    }

    @Test
    void consumeRejectsUnknownToken() {
        when(repository.findForUpdate(
                RefreshTokenService.hash("missing"), AuthTokenService.PASSWORD_RESET))
                .thenReturn(Optional.empty());

        assertThrows(ApiException.class,
                () -> service.consume("missing", AuthTokenService.PASSWORD_RESET));
    }

    @Test
    void issueReplacesExistingTokensOfSameType() {
        when(repository.save(any(AuthToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.issue(account, AuthTokenService.EMAIL_VERIFICATION);

        verify(repository).deleteByAccountIdAndType(
                account.getAccountId(), AuthTokenService.EMAIL_VERIFICATION);
    }

    private AuthToken token(LocalDateTime expiresAt, LocalDateTime usedAt) {
        AuthToken token = new AuthToken();
        token.setAccount(account);
        token.setTokenType(AuthTokenService.PASSWORD_RESET);
        token.setExpiresAt(expiresAt);
        token.setUsedAt(usedAt);
        token.setCreatedAt(NOW);
        return token;
    }
}
