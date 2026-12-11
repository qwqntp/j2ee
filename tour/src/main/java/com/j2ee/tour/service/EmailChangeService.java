package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.EmailChangeRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AuthToken;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AuthTokenRepository;
import com.j2ee.tour.repository.CustomerRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailChangeService {
    private final AccountRepository accounts;
    private final AuthTokenRepository tokenRepository;
    private final AuthTokenService tokens;
    private final SecurityMailDispatcher mail;
    private final PasswordEncoder passwords;
    private final RefreshTokenService refresh;
    private final CustomerRepository customers;
    private final Clock clock;

    public EmailChangeService(AccountRepository accounts, AuthTokenRepository tokenRepository,
                              AuthTokenService tokens, SecurityMailDispatcher mail,
                              PasswordEncoder passwords, RefreshTokenService refresh,
                              CustomerRepository customers, Clock clock) {
        this.accounts = accounts;
        this.tokenRepository = tokenRepository;
        this.tokens = tokens;
        this.mail = mail;
        this.passwords = passwords;
        this.refresh = refresh;
        this.customers = customers;
        this.clock = clock;
    }

    private Account lock(Long id) {
        return accounts.findByIdForUpdate(id)
                .filter(a -> Integer.valueOf(1).equals(a.getStatus()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Account not available"));
    }

    @Transactional
    public void reauthenticate(Long id) {
        Account account = lock(id);
        if (!Integer.valueOf(1).equals(account.getEmailVerified())
                || account.getAccountEmail() == null || account.getAccountEmail().isBlank()) {
            throw new ApiException(HttpStatus.CONFLICT, "A verified current email is required");
        }
        String proof = tokens.issue(account, AuthTokenService.EMAIL_CHANGE_PROOF);
        mail.emailChangeToken(account, account.getAccountEmail(), AuthTokenService.EMAIL_CHANGE_PROOF, proof);
    }

    @Transactional
    public String request(Long id, EmailChangeRequest request) {
        Account account = lock(id);
        if (!Integer.valueOf(1).equals(account.getEmailVerified())
                || account.getAccountEmail() == null || account.getAccountEmail().isBlank()) {
            throw new ApiException(HttpStatus.CONFLICT, "A verified current email is required");
        }
        if (!Boolean.FALSE.equals(account.getPasswordSet())) {
            String password = request.currentPassword();
            if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72
                    || !passwords.matches(password, account.getPassword())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Reauthentication failed");
            }
        } else {
            String raw = request.emailProof();
            if (raw == null || raw.isBlank()
                    || !id.equals(tokenRepository.findAccountId(RefreshTokenService.hash(raw),
                            AuthTokenService.EMAIL_CHANGE_PROOF).orElse(null))) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Reauthentication failed");
            }
            AuthToken proof = tokens.consume(request.emailProof(), AuthTokenService.EMAIL_CHANGE_PROOF);
            if (!id.equals(proof.getAccount().getAccountId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Reauthentication failed");
            }
        }
        String email = request.newEmail().trim();
        if (email.equalsIgnoreCase(account.getAccountEmail())
                || accounts.existsByAccountEmailIgnoreCaseAndAccountIdNot(email, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email is already in use");
        }
        account.setPendingEmail(email);
        accounts.save(account);
        String token = tokens.issue(account, AuthTokenService.EMAIL_CHANGE);
        mail.emailChangeToken(account, email, AuthTokenService.EMAIL_CHANGE, token);
        return account.getPendingEmail();
    }

    @Transactional
    public String resend(Long id) {
        Account account = lock(id);
        if (account.getPendingEmail() == null) throw new ApiException(HttpStatus.CONFLICT, "No pending email change");
        String token = tokens.issue(account, AuthTokenService.EMAIL_CHANGE);
        mail.emailChangeToken(account, account.getPendingEmail(), AuthTokenService.EMAIL_CHANGE, token);
        return account.getPendingEmail();
    }

    @Transactional
    public String cancel(Long id) {
        Account account = lock(id);
        account.setPendingEmail(null);
        tokenRepository.deleteByAccountIdAndType(id, AuthTokenService.EMAIL_CHANGE);
        tokenRepository.deleteByAccountIdAndType(id, AuthTokenService.EMAIL_CHANGE_PROOF);
        accounts.save(account);
        return account.getPendingEmail();
    }

    @Transactional
    public void verify(String raw) {
        if (raw == null || raw.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid or expired token");
        Long id = tokenRepository.findAccountId(RefreshTokenService.hash(raw), AuthTokenService.EMAIL_CHANGE)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Invalid or expired token"));
        Account account = lock(id);
        tokens.consume(raw, AuthTokenService.EMAIL_CHANGE);
        String next = account.getPendingEmail();
        if (next == null) throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid or expired token");
        if (accounts.existsByAccountEmailIgnoreCaseAndAccountIdNot(next, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email is already in use");
        }
        String old = account.getAccountEmail();
        account.setAccountEmail(next);
        account.setPendingEmail(null);
        account.setEmailVerified(1);
        account.setTokenVersion((account.getTokenVersion() == null ? 0 : account.getTokenVersion()) + 1);
        account.setAccountUpdatedAt(LocalDateTime.now(clock));
        try {
            // Flush here so the unique-index race is reported before any side effects.
            accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                        && "uq_accounts_email_lower".equalsIgnoreCase(violation.getConstraintName())) {
                    // ApiException is unchecked: the enclosing transaction must roll back.
                    throw new ApiException(HttpStatus.CONFLICT, "Email is already in use");
                }
            }
            throw exception;
        }
        customers.findByAccountAccountId(id).ifPresent(customer -> {
            customer.setCustomerEmail(next);
            customers.save(customer);
        });
        tokenRepository.deleteByAccountIdAndType(id, AuthTokenService.PASSWORD_RESET);
        tokenRepository.deleteByAccountIdAndType(id, AuthTokenService.EMAIL_VERIFICATION);
        tokenRepository.deleteByAccountIdAndType(id, AuthTokenService.EMAIL_CHANGE_PROOF);
        refresh.revokeAllForAccount(id);
        mail.emailChanged(account.getAccountId(), old);
    }
}
