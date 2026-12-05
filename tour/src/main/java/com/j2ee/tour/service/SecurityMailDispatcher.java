package com.j2ee.tour.service;

import com.j2ee.tour.messaging.SecurityEmailOutbox;
import com.j2ee.tour.messaging.InAppEventOutbox;
import com.j2ee.tour.model.Account;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component
public class SecurityMailDispatcher {
    private final SecurityEmailOutbox outbox;
    private final EmailService mail;
    private final AfterCommitMailDispatcher legacy;
    private final InAppEventOutbox inapp;

    public SecurityMailDispatcher(@Nullable SecurityEmailOutbox outbox, EmailService mail,
                                  AfterCommitMailDispatcher legacy, InAppEventOutbox inapp) {
        this.outbox = outbox;
        this.mail = mail;
        this.legacy = legacy;
        this.inapp = inapp;
    }

    public void dispatch(Account account, String type, String token) {
        String recipient = account.getAccountEmail();
        if (outbox != null) {
            outbox.enqueue(account.getAccountId(), recipient, type, token);
        } else if (AuthTokenService.PASSWORD_RESET.equals(type)) {
            legacy.dispatch(() -> mail.sendPasswordReset(recipient, token));
        } else if (AuthTokenService.EMAIL_VERIFICATION.equals(type)) {
            legacy.dispatch(() -> mail.sendEmailVerification(recipient, token));
        } else {
            throw new IllegalArgumentException("Unsupported security email");
        }
    }

    public void passwordChanged(Account account) {
        inapp.enqueuePasswordChanged(account);
        if (outbox != null) outbox.enqueuePasswordChanged(account.getAccountId(), account.getAccountEmail());
    }
}
