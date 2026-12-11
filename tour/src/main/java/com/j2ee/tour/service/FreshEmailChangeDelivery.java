package com.j2ee.tour.service;

import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AuthTokenRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Validates the token while holding account and token locks through the SMTP attempt. */
@Service
public class FreshEmailChangeDelivery {
    private final AccountRepository accounts;
    private final AuthTokenRepository tokens;
    private final EmailService mail;
    private final Clock clock;

    public FreshEmailChangeDelivery(AccountRepository accounts, AuthTokenRepository tokens,
                                    EmailService mail, Clock clock) {
        this.accounts = accounts;
        this.tokens = tokens;
        this.mail = mail;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void send(Long id, String recipient, String type, String raw) {
        var account = accounts.findByIdForUpdate(id).orElse(null);
        if (account == null) return;
        String expected = AuthTokenService.EMAIL_CHANGE.equals(type)
                ? account.getPendingEmail() : account.getAccountEmail();
        if (expected == null || !expected.equalsIgnoreCase(recipient)) return;
        if (AuthTokenService.EMAIL_VERIFICATION.equals(type)
                && Integer.valueOf(1).equals(account.getEmailVerified())) return;
        var token = tokens.findForUpdate(RefreshTokenService.hash(raw), type).orElse(null);
        if (token == null || !id.equals(token.getAccount().getAccountId())
                || token.getUsedAt() != null || !token.getExpiresAt().isAfter(LocalDateTime.now(clock))) return;
        mail.sendSecurityEmailNow(type, recipient, raw);
    }
}
