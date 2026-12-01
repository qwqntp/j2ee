package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.ChangePasswordRequest;
import com.j2ee.tour.dto.request.LoginRequest;
import com.j2ee.tour.dto.request.RegisterRequest;
import com.j2ee.tour.dto.request.ResetPasswordRequest;
import com.j2ee.tour.dto.request.VerifyEmailRequest;
import com.j2ee.tour.dto.response.AccountResponse;
import com.j2ee.tour.mapper.AccountMapper;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.model.AuthToken;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AccountRoleRepository;
import com.j2ee.tour.security.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;

@Service
public class AuthService {

    private static final String DEFAULT_ROLE = "ROLE_USER";
    private static final int ACTIVE = 1;
    private static final int BCRYPT_MAX_BYTES = 72;
    // BCrypt hash of an arbitrary value, used to keep unknown-user login timing similar.
    private static final String DUMMY_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final AccountRepository accountRepository;
    private final AccountRoleRepository roleRepository;
    private final RefreshTokenService refreshTokenService;
    private final AuthTokenService authTokenService;
    private final EmailService emailService;
    private final AfterCommitMailDispatcher mailDispatcher;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Clock clock;
    private final boolean requireEmailVerification;

    public AuthService(AccountRepository accountRepository,
                       AccountRoleRepository roleRepository,
                       RefreshTokenService refreshTokenService,
                       AuthTokenService authTokenService,
                       EmailService emailService,
                       AfterCommitMailDispatcher mailDispatcher,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       Clock clock,
                       @Value("${app.auth.require-email-verification:true}")
                       boolean requireEmailVerification) {
        this.accountRepository = accountRepository;
        this.roleRepository = roleRepository;
        this.refreshTokenService = refreshTokenService;
        this.authTokenService = authTokenService;
        this.emailService = emailService;
        this.mailDispatcher = mailDispatcher;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.clock = clock;
        this.requireEmailVerification = requireEmailVerification;
    }

    @Transactional
    public AuthResult register(RegisterRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Password must be at most 72 bytes");
        }
        if (accountRepository.existsByUsername(request.username())) {
            throw new ApiException(HttpStatus.CONFLICT, "Username already exists");
        }
        // The app check gives a friendly message; the DB unique index is the final guard.
        if (accountRepository.existsByAccountEmailIgnoreCase(request.email())) {
            throw new ApiException(HttpStatus.CONFLICT, "Email already exists");
        }

        AccountRole role = roleRepository.findByRoleName(DEFAULT_ROLE)
                .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Default role is missing"));

        LocalDateTime now = LocalDateTime.now(clock);
        Account account = new Account();
        account.setUsername(request.username());
        account.setPassword(passwordEncoder.encode(request.password()));
        account.setPasswordSet(true);
        account.setAccountEmail(request.email());
        account.setEmailVerified(0);
        account.setStatus(ACTIVE);
        account.setAccountCreatedAt(now);
        account.setAccountUpdatedAt(now);
        account.setRole(role);
        accountRepository.save(account);

        String verificationToken = authTokenService.issue(account, AuthTokenService.EMAIL_VERIFICATION);
        mailDispatcher.dispatch(() ->
                emailService.sendEmailVerification(account.getAccountEmail(), verificationToken));
        if (!requireEmailVerification) {
            return issue(account, refreshTokenService.issue(account));
        }
        // Email verification is required: no usable session is handed out. The account awaits
        // verification and must recover through the verify-email / login / resend flow.
        return new AuthResult(null, null, AccountMapper.toResponse(account));
    }

    @Transactional
    public AuthResult login(LoginRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
        }
        Account account = accountRepository.findByUsername(request.username()).orElse(null);
        if (account == null) {
            passwordEncoder.matches(request.password(), DUMMY_HASH);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
        }
        if (!passwordEncoder.matches(request.password(), account.getPassword())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
        }
        if (account.getStatus() == null || account.getStatus() != ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Account is disabled");
        }
        if (requireEmailVerification && !isEmailVerified(account)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Email not verified");
        }
        return issue(account, refreshTokenService.issue(account));
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthResult refresh(String rawToken) {
        RefreshTokenService.Rotation rotation = refreshTokenService.rotate(rawToken);
        Account account = rotation.account();
        if (requireEmailVerification && !isEmailVerified(account)) {
            // Re-check on every refresh: a session minted before an email change (which resets
            // emailVerified) or before verification completed must not keep working.
            refreshTokenService.revokeAllForAccount(account.getAccountId());
            throw new ApiException(HttpStatus.FORBIDDEN, "Email not verified");
        }
        return issue(account, rotation.refreshToken());
    }

    public void logout(String rawToken) {
        refreshTokenService.revoke(rawToken);
    }

    @Transactional
    public void forgotPassword(String email) {
        accountRepository.findByAccountEmailIgnoreCase(email.trim())
                .ifPresent(account -> {
                    String token = authTokenService.issue(account, AuthTokenService.PASSWORD_RESET);
                    mailDispatcher.dispatch(() ->
                            emailService.sendPasswordReset(account.getAccountEmail(), token));
                });
    }

    /**
     * Re-issues an email verification token. Unknown and already-verified addresses
     * get the same silent result so the endpoint cannot be used to probe accounts.
     */
    @Transactional
    public void resendVerification(String email) {
        accountRepository.findByAccountEmailIgnoreCase(email.trim())
                .filter(account -> !isEmailVerified(account))
                .ifPresent(account -> {
                    String token = authTokenService.issue(
                            account, AuthTokenService.EMAIL_VERIFICATION);
                    mailDispatcher.dispatch(() ->
                            emailService.sendEmailVerification(account.getAccountEmail(), token));
                });
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Password must be at most 72 bytes");
        }
        AuthToken token = authTokenService.consume(
                request.token(), AuthTokenService.PASSWORD_RESET);
        Account account = token.getAccount();
        account.setPassword(passwordEncoder.encode(request.newPassword()));
        account.setPasswordSet(true);
        account.setTokenVersion(nextTokenVersion(account));
        account.setAccountUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);
        refreshTokenService.revokeAllForAccount(account.getAccountId());
    }

    /**
     * Wrong current passwords are 400, not 401: the frontend treats 401 as an expired session.
     * All refresh tokens are revoked and a fresh one is returned; already-issued access tokens
     * stay valid until their normal 15-minute expiry.
     */
    @Transactional
    public AuthResult changePassword(Long accountId, ChangePasswordRequest request) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Account not found"));
        if (!hasUsablePassword(account)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "This account has no password set. Use \"Forgot password\" to set one.");
        }
        if (request.currentPassword().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES
                || !passwordEncoder.matches(request.currentPassword(), account.getPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Password must be at most 72 bytes");
        }
        if (passwordEncoder.matches(request.newPassword(), account.getPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "New password must be different from the current password");
        }

        account.setPassword(passwordEncoder.encode(request.newPassword()));
        account.setTokenVersion(nextTokenVersion(account));
        account.setAccountUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);
        refreshTokenService.revokeAllForAccount(accountId);
        return issue(account, refreshTokenService.issue(account));
    }

    @Transactional
    public void verifyEmail(VerifyEmailRequest request) {
        AuthToken token = authTokenService.consume(
                request.token(), AuthTokenService.EMAIL_VERIFICATION);
        Account account = token.getAccount();
        account.setEmailVerified(1);
        account.setAccountUpdatedAt(LocalDateTime.now(clock));
        accountRepository.save(account);
    }

    @Transactional(readOnly = true)
    public AccountResponse me(Long accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Account not found"));
        return AccountMapper.toResponse(account);
    }

    private static int nextTokenVersion(Account account) {
        return (account.getTokenVersion() == null ? 0 : account.getTokenVersion()) + 1;
    }

    private boolean isEmailVerified(Account account) {
        return account.getEmailVerified() != null && account.getEmailVerified() == 1;
    }

    private boolean hasUsablePassword(Account account) {
        // Legacy rows may predate password_set; treat null as a usable password.
        return account.getPasswordSet() == null || account.getPasswordSet();
    }

    private AuthResult issue(Account account, String refreshToken) {
        String accessToken = jwtService.issue(
                account.getAccountId(),
                account.getUsername(),
                account.getRole().getRoleName(),
                account.getTokenVersion());
        return new AuthResult(accessToken, refreshToken, AccountMapper.toResponse(account));
    }

    public record AuthResult(String accessToken, String refreshToken, AccountResponse account) {
    }
}
