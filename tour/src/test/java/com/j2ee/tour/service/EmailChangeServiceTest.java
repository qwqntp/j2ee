package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.EmailChangeRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AuthToken;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AuthTokenRepository;
import com.j2ee.tour.repository.CustomerRepository;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailChangeServiceTest {
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AuthTokenRepository tokenRepository = mock(AuthTokenRepository.class);
    private final AuthTokenService tokens = mock(AuthTokenService.class);
    private final SecurityMailDispatcher mail = mock(SecurityMailDispatcher.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final RefreshTokenService refresh = mock(RefreshTokenService.class);
    private final CustomerRepository customers = mock(CustomerRepository.class);
    private final EmailChangeService service = new EmailChangeService(accounts, tokenRepository, tokens,
            mail, passwords, refresh, customers, Clock.systemUTC());
    private Account account;

    @BeforeEach
    void setup() {
        account = new Account();
        account.setAccountId(1L);
        account.setAccountEmail("old@example.com");
        account.setEmailVerified(1);
        account.setStatus(1);
        account.setPassword("hash");
        when(accounts.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
    }

    @Test
    void requestKeepsOldEmailUntilVerification() {
        when(passwords.matches("secret", "hash")).thenReturn(true);
        when(tokens.issue(account, AuthTokenService.EMAIL_CHANGE)).thenReturn("token");
        assertThat(service.request(1L, new EmailChangeRequest(" new@example.com ", "secret", null)))
                .isEqualTo("new@example.com");
        assertThat(account.getAccountEmail()).isEqualTo("old@example.com");
        assertThat(account.getPendingEmail()).isEqualTo("new@example.com");
        verify(mail).emailChangeToken(account, "new@example.com", AuthTokenService.EMAIL_CHANGE, "token");
    }

    @Test
    void wrongPasswordDoesNotCreatePendingChange() {
        assertThatThrownBy(() -> service.request(1L,
                new EmailChangeRequest("new@example.com", "bad", null))).isInstanceOf(ApiException.class);
        assertThat(account.getPendingEmail()).isNull();
        verifyNoInteractions(tokens, mail);
    }

    @Test
    void googleOnlyAccountMustProvideProofBelongingToIt() {
        account.setPasswordSet(false);
        Account other = new Account();
        other.setAccountId(2L);
        AuthToken proof = new AuthToken();
        proof.setAccount(other);
        when(tokenRepository.findAccountId(RefreshTokenService.hash("proof"), AuthTokenService.EMAIL_CHANGE_PROOF))
                .thenReturn(Optional.of(2L));
        assertThatThrownBy(() -> service.request(1L,
                new EmailChangeRequest("new@example.com", null, "proof"))).isInstanceOf(ApiException.class);
        assertThat(account.getPendingEmail()).isNull();
    }

    @Test
    void googleOnlyAccountCanUseProofForItsOwnAccount() {
        account.setPasswordSet(false);
        AuthToken proof = new AuthToken();
        proof.setAccount(account);
        when(tokenRepository.findAccountId(RefreshTokenService.hash("proof"), AuthTokenService.EMAIL_CHANGE_PROOF))
                .thenReturn(Optional.of(1L));
        when(tokens.consume("proof", AuthTokenService.EMAIL_CHANGE_PROOF)).thenReturn(proof);
        when(tokens.issue(account, AuthTokenService.EMAIL_CHANGE)).thenReturn("verification");
        service.request(1L, new EmailChangeRequest("new@example.com", null, "proof"));
        assertThat(account.getAccountEmail()).isEqualTo("old@example.com");
        assertThat(account.getPendingEmail()).isEqualTo("new@example.com");
        verify(passwords, never()).matches(anyString(), anyString());
    }

    @Test
    void resendSupersedesTokenForThePendingEmail() {
        account.setPendingEmail("new@example.com");
        when(tokens.issue(account, AuthTokenService.EMAIL_CHANGE)).thenReturn("replacement");
        assertThat(service.resend(1L)).isEqualTo("new@example.com");
        verify(mail).emailChangeToken(account, "new@example.com", AuthTokenService.EMAIL_CHANGE, "replacement");
    }

    @Test
    void verificationWithoutPendingEmailIsRejected() {
        when(tokenRepository.findAccountId(RefreshTokenService.hash("token"), AuthTokenService.EMAIL_CHANGE))
                .thenReturn(Optional.of(1L));
        assertThatThrownBy(() -> service.verify("token")).isInstanceOf(ApiException.class);
        verifyNoInteractions(refresh, mail);
    }

    @Test
    void uniqueEmailIndexRaceReturnsConflictAndDoesNotScheduleNotification() {
        account.setPendingEmail("new@example.com");
        when(tokenRepository.findAccountId(RefreshTokenService.hash("token"), AuthTokenService.EMAIL_CHANGE))
                .thenReturn(Optional.of(1L));
        var cause = new org.hibernate.exception.ConstraintViolationException("conflict",
                new java.sql.SQLException("duplicate", "23505"), "uq_accounts_email_lower");
        when(accounts.saveAndFlush(account)).thenThrow(new org.springframework.dao.DataIntegrityViolationException("conflict", cause));
        assertThatThrownBy(() -> service.verify("token"))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(org.springframework.http.HttpStatus.CONFLICT));
        verifyNoInteractions(mail);
    }

    @Test
    void unrelatedIntegrityErrorsAreNotMisreportedAsEmailConflict() {
        account.setPendingEmail("new@example.com");
        when(tokenRepository.findAccountId(RefreshTokenService.hash("token"), AuthTokenService.EMAIL_CHANGE))
                .thenReturn(Optional.of(1L));
        var failure = new org.springframework.dao.DataIntegrityViolationException("other");
        when(accounts.saveAndFlush(account)).thenThrow(failure);
        assertThatThrownBy(() -> service.verify("token")).isSameAs(failure);
        verifyNoInteractions(mail);
    }

    @Test
    void verifyChangesAddressAndInvalidatesRecoveryAndSessions() {
        account.setPendingEmail("new@example.com");
        account.setTokenVersion(4);
        when(tokenRepository.findAccountId(RefreshTokenService.hash("token"), AuthTokenService.EMAIL_CHANGE))
                .thenReturn(Optional.of(1L));
        service.verify("token");
        assertThat(account.getAccountEmail()).isEqualTo("new@example.com");
        assertThat(account.getPendingEmail()).isNull();
        assertThat(account.getTokenVersion()).isEqualTo(5);
        verify(refresh).revokeAllForAccount(1L);
        verify(tokenRepository).deleteByAccountIdAndType(1L, AuthTokenService.PASSWORD_RESET);
        verify(tokenRepository).deleteByAccountIdAndType(1L, AuthTokenService.EMAIL_VERIFICATION);
        verify(mail).emailChanged(1L, "old@example.com");
    }

    @Test
    void cancellationInvalidatesProofAndVerification() {
        account.setPendingEmail("new@example.com");
        assertThat(service.cancel(1L)).isNull();
        assertThat(account.getPendingEmail()).isNull();
        verify(tokenRepository).deleteByAccountIdAndType(1L, AuthTokenService.EMAIL_CHANGE);
        verify(tokenRepository).deleteByAccountIdAndType(1L, AuthTokenService.EMAIL_CHANGE_PROOF);
    }
}
