package com.j2ee.tour.service;

import com.j2ee.tour.messaging.SecurityEmailOutbox;
import com.j2ee.tour.model.Account;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.mockito.Mockito.*;

class SecurityMailDispatcherTest {
    @Test
    void passwordChangeQueuesTokenFreeNotificationOnlyWhenEnabled() {
        var outbox = mock(SecurityEmailOutbox.class);
        var mail = mock(EmailService.class);
        var account = new Account();
        account.setAccountId(7L);
        account.setAccountEmail("test@example.invalid");
        var inapp = mock(com.j2ee.tour.messaging.InAppEventOutbox.class);
        new SecurityMailDispatcher(outbox, mail, new AfterCommitMailDispatcher(), inapp).passwordChanged(account);
        new SecurityMailDispatcher(null, mail, new AfterCommitMailDispatcher(), inapp).passwordChanged(account);
        verify(outbox).enqueuePasswordChanged(7L, "test@example.invalid");
        verify(inapp, times(2)).enqueuePasswordChanged(account);
        verifyNoInteractions(mail);
    }
    @Test
    void enabledRecordsIntentWithoutLegacySend() {
        var outbox = mock(SecurityEmailOutbox.class);
        var mail = mock(EmailService.class);
        var account = new Account();
        account.setAccountId(7L);
        account.setAccountEmail("test@example.invalid");
        var dispatcher = new SecurityMailDispatcher(outbox, mail, new AfterCommitMailDispatcher(),
                mock(com.j2ee.tour.messaging.InAppEventOutbox.class));
        dispatcher.dispatch(account, "PASSWORD_RESET", "synthetic-token");
        verify(outbox).enqueue(7L, "test@example.invalid", "PASSWORD_RESET", "synthetic-token");
        verifyNoInteractions(mail);
    }

    @Test
    void disabledDefersLegacyMailUntilCommit() {
        var mail = mock(EmailService.class);
        var account = new Account();
        account.setAccountEmail("test@example.invalid");
        var dispatcher = new SecurityMailDispatcher(null, mail, new AfterCommitMailDispatcher(),
                mock(com.j2ee.tour.messaging.InAppEventOutbox.class));
        TransactionSynchronizationManager.initSynchronization();
        try {
            dispatcher.dispatch(account, "EMAIL_VERIFICATION", "synthetic-token");
            verifyNoInteractions(mail);
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(mail).sendEmailVerification("test@example.invalid", "synthetic-token");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
