package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.ChangePasswordRequest;
import com.j2ee.tour.dto.request.LoginRequest;
import com.j2ee.tour.dto.request.RegisterRequest;
import com.j2ee.tour.dto.request.ResetPasswordRequest;
import com.j2ee.tour.dto.request.VerifyEmailRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.model.AuthToken;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AccountRoleRepository;
import com.j2ee.tour.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-10-26T00:00:00Z"),
            ZoneId.of("Asia/Ho_Chi_Minh"));

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AccountRoleRepository roleRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private AuthTokenService authTokenService;

    @Mock
    private EmailService emailService;
    @Mock
    private FreshEmailChangeDelivery freshDelivery;

    private final AfterCommitMailDispatcher mailDispatcher = new AfterCommitMailDispatcher();
    private SecurityMailDispatcher securityMail;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        securityMail = org.mockito.Mockito.spy(new SecurityMailDispatcher(null, emailService, mailDispatcher,
                org.mockito.Mockito.mock(com.j2ee.tour.messaging.InAppEventOutbox.class)));
        securityMail.setFreshEmailChangeDelivery(freshDelivery);
        authService = newAuthService(true);
    }

    private AuthService newAuthService(boolean requireEmailVerification) {
        return new AuthService(
                accountRepository,
                roleRepository,
                refreshTokenService,
                authTokenService,
                securityMail,
                passwordEncoder,
                jwtService,
                CLOCK,
                requireEmailVerification);
    }

    @Test
    void registerRejectsPasswordOver72Utf8Bytes() {
        String password = "€".repeat(25);
        assertThat(password.getBytes(StandardCharsets.UTF_8)).hasSize(75);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("new-user", password, "new@example.com")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verifyNoInteractions(accountRepository, roleRepository, refreshTokenService);
    }

    @Test
    void staffLoginAndRefreshUseTheDatabaseRole() {
        Account staff = account();
        staff.getRole().setRoleName("ROLE_STAFF");
        when(accountRepository.findByUsername(staff.getUsername())).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("password123", staff.getPassword())).thenReturn(true);
        when(refreshTokenService.issue(staff)).thenReturn("refresh-staff");
        when(jwtService.issue(eq(staff.getAccountId()), eq(staff.getUsername()), eq("ROLE_STAFF"), anyInt())).thenReturn("staff-jwt");
        when(refreshTokenService.rotate("refresh-staff"))
                .thenReturn(new RefreshTokenService.Rotation(staff, "refresh-next"));

        var login = authService.login(new LoginRequest(staff.getUsername(), "password123"));
        var refresh = authService.refresh("refresh-staff");

        assertThat(login.account().roleName()).isEqualTo("ROLE_STAFF");
        assertThat(refresh.account().roleName()).isEqualTo("ROLE_STAFF");
        assertThat(refresh.accessToken()).isEqualTo("staff-jwt");
    }

    @Test
    void registerRejectsDuplicateEmailCaseInsensitively() {
        when(accountRepository.existsByUsername("new-user")).thenReturn(false);
        when(accountRepository.existsByAccountEmailIgnoreCase("New@Example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("new-user", "password123", "New@Example.com")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.CONFLICT));

        verify(accountRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void registerSendsEmailVerificationToken() {
        AccountRole role = account().getRole();
        when(accountRepository.existsByUsername("new-user")).thenReturn(false);
        when(accountRepository.existsByAccountEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(roleRepository.findByRoleName("ROLE_USER")).thenReturn(Optional.of(role));
        when(passwordEncoder.encode("password123")).thenReturn("hash");
        when(authTokenService.issue(any(Account.class), eq(AuthTokenService.EMAIL_VERIFICATION)))
                .thenReturn("verify-token");

        var result = authService.register(new RegisterRequest("new-user", "password123", "new@example.com"));

        assertThat(result.accessToken()).isNull();
        assertThat(result.refreshToken()).isNull();
        verify(freshDelivery).send(any(), eq("new@example.com"), eq("EMAIL_VERIFICATION"), eq("verify-token"));
        verify(refreshTokenService, never()).issue(any(Account.class));
        verify(jwtService, never()).issue(any(), any(), any());
    }

    @Test
    void registerDefersTheVerificationEmailUntilCommit() {
        stubSuccessfulRegistration();

        TransactionSynchronizationManager.initSynchronization();
        try {
            authService.register(new RegisterRequest("new-user", "password123", "new@example.com"));

            verifyNoInteractions(emailService);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(freshDelivery).send(any(), eq("new@example.com"), eq("EMAIL_VERIFICATION"), eq("verify-token"));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void rolledBackRegistrationSendsNoVerificationEmail() {
        stubSuccessfulRegistration();

        TransactionSynchronizationManager.initSynchronization();
        try {
            authService.register(new RegisterRequest("new-user", "password123", "new@example.com"));
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(
                            TransactionSynchronization.STATUS_ROLLED_BACK));

            verifyNoInteractions(emailService);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void forgotPasswordDefersTheResetEmailUntilCommit() {
        Account account = account();
        when(accountRepository.findByEmailForUpdate("user01@example.com"))
                .thenReturn(Optional.of(account));
        when(authTokenService.issue(account, AuthTokenService.PASSWORD_RESET))
                .thenReturn("reset-token");

        TransactionSynchronizationManager.initSynchronization();
        try {
            authService.forgotPassword("user01@example.com");

            verifyNoInteractions(emailService);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(freshDelivery).send(eq(1L), eq("user01@example.com"), eq("PASSWORD_RESET"), eq("reset-token"));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void stubSuccessfulRegistration() {
        AccountRole role = account().getRole();
        when(accountRepository.existsByUsername("new-user")).thenReturn(false);
        when(accountRepository.existsByAccountEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(roleRepository.findByRoleName("ROLE_USER")).thenReturn(Optional.of(role));
        when(passwordEncoder.encode("password123")).thenReturn("hash");
        when(authTokenService.issue(any(Account.class), eq(AuthTokenService.EMAIL_VERIFICATION)))
                .thenReturn("verify-token");
    }

    @Test
    void forgotPasswordDoesNotRevealUnknownEmail() {
        when(accountRepository.findByEmailForUpdate("missing@example.com"))
                .thenReturn(Optional.empty());

        authService.forgotPassword("missing@example.com");

        verifyNoInteractions(authTokenService, emailService);
    }

    @Test
    void forgotPasswordSendsResetTokenForKnownEmail() {
        Account account = account();
        when(accountRepository.findByEmailForUpdate("user01@example.com"))
                .thenReturn(Optional.of(account));
        when(authTokenService.issue(account, AuthTokenService.PASSWORD_RESET))
                .thenReturn("reset-token");

        authService.forgotPassword("user01@example.com");

        verify(freshDelivery).send(eq(1L), eq("user01@example.com"), eq("PASSWORD_RESET"), eq("reset-token"));
    }

    @Test
    void resetPasswordConsumesTokenChangesPasswordAndRevokesRefreshTokens() {
        Account account = account();
        when(authTokenService.consume("reset-token", AuthTokenService.PASSWORD_RESET))
                .thenReturn(authToken(account));
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        authService.resetPassword(new ResetPasswordRequest("reset-token", "new-password"));

        assertThat(account.getPassword()).isEqualTo("new-hash");
        verify(accountRepository).save(account);
        verify(refreshTokenService).revokeAllForAccount(1L);
        verify(securityMail).passwordChanged(account);
    }

    @Test
    void resetPasswordRejectsExpiredOrReusedToken() {
        when(authTokenService.consume("expired", AuthTokenService.PASSWORD_RESET))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "Invalid or expired token"));

        assertThatThrownBy(() ->
                authService.resetPassword(new ResetPasswordRequest("expired", "new-password")))
                .isInstanceOf(ApiException.class)
                .hasMessage("Invalid or expired token");

        verify(accountRepository, never()).save(any(Account.class));
        verifyNoInteractions(emailService);
    }

    @Test
    void verifyEmailConsumesTokenAndMarksAccountVerified() {
        Account account = account();
        when(authTokenService.consume("verify-token", AuthTokenService.EMAIL_VERIFICATION))
                .thenReturn(authToken(account));

        authService.verifyEmail(new VerifyEmailRequest("verify-token"));

        assertThat(account.getEmailVerified()).isEqualTo(1);
        verify(accountRepository).save(account);
    }

    @Test
    void loginRejectsPasswordOver72Utf8Bytes() {
        String password = "€".repeat(25);

        assertThatThrownBy(() -> authService.login(new LoginRequest("user01", password)))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        verifyNoInteractions(accountRepository, passwordEncoder);
    }

    @Test
    void loginRejectsUnknownUsernameWithDummyHashCheck() {
        when(accountRepository.findByUsername("ghost")).thenReturn(Optional.empty());
        when(passwordEncoder.matches(eq("password123"), anyString())).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("ghost", "password123")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void loginReturnsAccessAndRefreshTokens() {
        Account account = account();
        when(accountRepository.findByUsername("user01")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("password123", account.getPassword())).thenReturn(true);
        when(refreshTokenService.issue(account)).thenReturn("refresh-1");
        when(jwtService.issue(eq(1L), eq("user01"), eq("ROLE_USER"), anyInt())).thenReturn("access-1");

        AuthService.AuthResult result = authService.login(new LoginRequest("user01", "password123"));

        assertThat(result.accessToken()).isEqualTo("access-1");
        assertThat(result.refreshToken()).isEqualTo("refresh-1");
        assertThat(result.account().id()).isEqualTo(1L);
        assertThat(result.account().roleName()).isEqualTo("ROLE_USER");
    }

    @Test
    void loginRejectsUnverifiedAccountWhenVerificationIsRequired() {
        Account account = account();
        account.setEmailVerified(0);
        when(accountRepository.findByUsername("user01")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("password123", account.getPassword())).thenReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("user01", "password123")))
                .isInstanceOf(ApiException.class)
                .hasMessage("Email not verified")
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(refreshTokenService, never()).issue(account);
    }

    @Test
    void loginAllowsUnverifiedAccountWhenVerificationIsDisabled() {
        AuthService lenient = newAuthService(false);
        Account account = account();
        account.setEmailVerified(0);
        when(accountRepository.findByUsername("user01")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("password123", account.getPassword())).thenReturn(true);
        when(refreshTokenService.issue(account)).thenReturn("refresh-1");
        when(jwtService.issue(eq(1L), eq("user01"), eq("ROLE_USER"), anyInt())).thenReturn("access-1");

        assertThat(lenient.login(new LoginRequest("user01", "password123")).accessToken())
                .isEqualTo("access-1");
    }

    @Test
    void resendVerificationIssuesTokenAndSendsVerificationEmail() {
        Account account = account();
        account.setEmailVerified(0);
        when(accountRepository.findByEmailForUpdate("user01@example.com"))
                .thenReturn(Optional.of(account));
        when(authTokenService.issue(account, AuthTokenService.EMAIL_VERIFICATION))
                .thenReturn("verify-token");

        authService.resendVerification(" user01@example.com ");

        verify(freshDelivery).send(eq(1L), eq("user01@example.com"), eq("EMAIL_VERIFICATION"), eq("verify-token"));
    }

    @Test
    void resendVerificationDefersTheEmailUntilCommit() {
        Account account = account();
        account.setEmailVerified(0);
        when(accountRepository.findByEmailForUpdate("user01@example.com"))
                .thenReturn(Optional.of(account));
        when(authTokenService.issue(account, AuthTokenService.EMAIL_VERIFICATION))
                .thenReturn("verify-token");

        TransactionSynchronizationManager.initSynchronization();
        try {
            authService.resendVerification("user01@example.com");

            verifyNoInteractions(emailService);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(freshDelivery).send(eq(1L), eq("user01@example.com"), eq("EMAIL_VERIFICATION"), eq("verify-token"));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void resendVerificationDoesNotRevealAnUnknownEmail() {
        when(accountRepository.findByEmailForUpdate("missing@example.com"))
                .thenReturn(Optional.empty());

        authService.resendVerification("missing@example.com");

        verifyNoInteractions(authTokenService, emailService);
    }

    @Test
    void resendVerificationSendsNothingForAnAlreadyVerifiedAccount() {
        when(accountRepository.findByEmailForUpdate("user01@example.com"))
                .thenReturn(Optional.of(account()));

        authService.resendVerification("user01@example.com");

        verifyNoInteractions(authTokenService, emailService);
    }

    @Test
    void loginRejectsDisabledAccount() {
        Account account = account();
        account.setStatus(0);
        when(accountRepository.findByUsername("user01")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("password123", account.getPassword())).thenReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("user01", "password123")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void refreshRotatesTokenAndIssuesNewAccessToken() {
        Account account = account();
        when(refreshTokenService.rotate("old-refresh"))
                .thenReturn(new RefreshTokenService.Rotation(account, "new-refresh"));
        when(jwtService.issue(eq(1L), eq("user01"), eq("ROLE_USER"), anyInt())).thenReturn("new-access");

        AuthService.AuthResult result = authService.refresh("old-refresh");

        assertThat(result.accessToken()).isEqualTo("new-access");
        assertThat(result.refreshToken()).isEqualTo("new-refresh");
    }

    @Test
    void refreshPropagatesReuseDetection() {
        when(refreshTokenService.rotate("revoked"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected"));

        assertThatThrownBy(() -> authService.refresh("revoked"))
                .isInstanceOf(ApiException.class)
                .hasMessage("Refresh token reuse detected");
    }

    @Test
    void refreshRejectsUnverifiedAccountAndRevokesTokens() {
        Account account = account();
        account.setEmailVerified(0);
        when(refreshTokenService.rotate("old-refresh"))
                .thenReturn(new RefreshTokenService.Rotation(account, "new-refresh"));

        assertThatThrownBy(() -> authService.refresh("old-refresh"))
                .isInstanceOf(ApiException.class)
                .hasMessage("Email not verified")
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(refreshTokenService).revokeAllForAccount(1L);
        verify(jwtService, never()).issue(any(), any(), any());
    }

    @Test
    void meMapsAccount() {
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account()));

        assertThat(authService.me(1L).email()).isEqualTo("user01@example.com");
    }

    @Test
    void resetPasswordMarksThePasswordAsUsable() {
        Account account = account();
        account.setPasswordSet(false);
        when(authTokenService.consume("reset-token", AuthTokenService.PASSWORD_RESET))
                .thenReturn(authToken(account));
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        authService.resetPassword(new ResetPasswordRequest("reset-token", "new-password"));

        assertThat(account.getPasswordSet()).isTrue();
        assertThat(account.getPassword()).isEqualTo("new-hash");
    }

    @Test
    void changePasswordRejectsAnAccountWithoutAUsablePassword() {
        Account account = account();
        account.setPasswordSet(false);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.changePassword(1L,
                new ChangePasswordRequest("any-password", "new-password")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Forgot password")
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.CONFLICT));

        verifyNoInteractions(passwordEncoder, refreshTokenService);
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void registerMarksThePasswordAsUsable() {
        AccountRole role = account().getRole();
        when(accountRepository.existsByUsername("new-user")).thenReturn(false);
        when(accountRepository.existsByAccountEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(roleRepository.findByRoleName("ROLE_USER")).thenReturn(Optional.of(role));
        when(passwordEncoder.encode("password123")).thenReturn("hash");
        when(authTokenService.issue(any(Account.class), eq(AuthTokenService.EMAIL_VERIFICATION)))
                .thenReturn("verify-token");

        authService.register(new RegisterRequest("new-user", "password123", "new@example.com"));

        org.mockito.ArgumentCaptor<Account> captor =
                org.mockito.ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(captor.capture());
        assertThat(captor.getValue().getPasswordSet()).isTrue();
        assertThat(captor.getValue().getGoogleSub()).isNull();
    }

    @Test
    void registerDoesNotIssueASessionWhileEmailVerificationIsRequired() {
        AccountRole role = account().getRole();
        when(accountRepository.existsByUsername("new-user")).thenReturn(false);
        when(accountRepository.existsByAccountEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(roleRepository.findByRoleName("ROLE_USER")).thenReturn(Optional.of(role));
        when(passwordEncoder.encode("password123")).thenReturn("hash");
        when(authTokenService.issue(any(Account.class), eq(AuthTokenService.EMAIL_VERIFICATION)))
                .thenReturn("verify-token");

        AuthService.AuthResult result = authService.register(
                new RegisterRequest("new-user", "password123", "new@example.com"));

        assertThat(result.accessToken()).isNull();
        assertThat(result.refreshToken()).isNull();
        assertThat(result.account().username()).isEqualTo("new-user");
        verify(refreshTokenService, never()).issue(any(Account.class));
        verify(jwtService, never()).issue(any(), any(), any());
    }

    @Test
    void registerIssuesASessionWhenEmailVerificationIsDisabled() {
        AuthService lenient = newAuthService(false);
        AccountRole role = account().getRole();
        when(accountRepository.existsByUsername("new-user")).thenReturn(false);
        when(accountRepository.existsByAccountEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(roleRepository.findByRoleName("ROLE_USER")).thenReturn(Optional.of(role));
        when(passwordEncoder.encode("password123")).thenReturn("hash");
        when(authTokenService.issue(any(Account.class), eq(AuthTokenService.EMAIL_VERIFICATION)))
                .thenReturn("verify-token");
        when(refreshTokenService.issue(any(Account.class))).thenReturn("refresh-1");
        when(jwtService.issue(any(), eq("new-user"), eq("ROLE_USER"), anyInt())).thenReturn("access-1");

        AuthService.AuthResult result = lenient.register(
                new RegisterRequest("new-user", "password123", "new@example.com"));

        assertThat(result.accessToken()).isEqualTo("access-1");
        assertThat(result.refreshToken()).isEqualTo("refresh-1");
    }

    @Test
    void changePasswordRejectsWrongCurrentPasswordWithBadRequest() {
        Account account = account();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong-password", account.getPassword())).thenReturn(false);

        assertThatThrownBy(() -> authService.changePassword(1L,
                new ChangePasswordRequest("wrong-password", "new-password")))
                .isInstanceOf(ApiException.class)
                .hasMessage("Current password is incorrect")
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(accountRepository, never()).save(any(Account.class));
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void changePasswordRejectsNewPasswordMatchingTheCurrentHash() {
        Account account = account();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("same-password", account.getPassword())).thenReturn(true);

        assertThatThrownBy(() -> authService.changePassword(1L,
                new ChangePasswordRequest("same-password", "same-password")))
                .isInstanceOf(ApiException.class)
                .hasMessage("New password must be different from the current password");

        verify(accountRepository, never()).save(any(Account.class));
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void changePasswordRejectsNewPasswordOver72Utf8Bytes() {
        Account account = account();
        String newPassword = "€".repeat(25);
        assertThat(newPassword.getBytes(StandardCharsets.UTF_8)).hasSize(75);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("old-password", account.getPassword())).thenReturn(true);

        assertThatThrownBy(() -> authService.changePassword(1L,
                new ChangePasswordRequest("old-password", newPassword)))
                .isInstanceOf(ApiException.class)
                .hasMessage("Password must be at most 72 bytes");

        verify(accountRepository, never()).save(any(Account.class));
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    void changePasswordAcceptsExactly72Utf8Bytes() {
        Account account = account();
        String newPassword = "a".repeat(72);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("old-password", account.getPassword())).thenReturn(true);
        when(passwordEncoder.matches(newPassword, account.getPassword())).thenReturn(false);
        when(passwordEncoder.encode(newPassword)).thenReturn("new-hash");
        when(refreshTokenService.issue(account)).thenReturn("refresh-2");
        when(jwtService.issue(eq(1L), eq("user01"), eq("ROLE_USER"), anyInt())).thenReturn("access-2");

        AuthService.AuthResult result = authService.changePassword(
                1L, new ChangePasswordRequest("old-password", newPassword));

        assertThat(result.refreshToken()).isEqualTo("refresh-2");
        assertThat(account.getPassword()).isEqualTo("new-hash");
    }

    @Test
    void changePasswordRevokesAllRefreshTokensAndReturnsNewPair() {
        Account account = account();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("old-password", account.getPassword())).thenReturn(true);
        when(passwordEncoder.matches("new-password", account.getPassword())).thenReturn(false);
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");
        when(refreshTokenService.issue(account)).thenReturn("refresh-2");
        when(jwtService.issue(eq(1L), eq("user01"), eq("ROLE_USER"), anyInt())).thenReturn("access-2");

        AuthService.AuthResult result = authService.changePassword(
                1L, new ChangePasswordRequest("old-password", "new-password"));

        assertThat(account.getPassword()).isEqualTo("new-hash");
        assertThat(account.getAccountUpdatedAt()).isEqualTo(LocalDateTime.now(CLOCK));
        assertThat(result.accessToken()).isEqualTo("access-2");
        assertThat(result.refreshToken()).isEqualTo("refresh-2");
        verify(accountRepository).save(account);
        verify(refreshTokenService).revokeAllForAccount(1L);
        verify(refreshTokenService).issue(account);
        verify(securityMail).passwordChanged(account);
    }

    @Test
    void changePasswordRejectsUnknownAccount() {
        when(accountRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.changePassword(99L,
                new ChangePasswordRequest("old-password", "new-password")))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        verifyNoInteractions(refreshTokenService);
    }

    private AuthToken authToken(Account account) {
        AuthToken token = new AuthToken();
        token.setAccount(account);
        token.setTokenType(AuthTokenService.PASSWORD_RESET);
        return token;
    }

    private Account account() {
        AccountRole role = new AccountRole();
        role.setAccountRoleId(2L);
        role.setRoleName("ROLE_USER");

        Account account = new Account();
        account.setAccountId(1L);
        account.setUsername("user01");
        account.setPassword("$2a$10$hash");
        account.setAccountEmail("user01@example.com");
        account.setEmailVerified(1);
        account.setStatus(1);
        account.setAccountCreatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        account.setAccountUpdatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        account.setRole(role);
        return account;
    }
}
