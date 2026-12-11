package com.j2ee.tour.service;

import com.j2ee.tour.messaging.SecurityEmailOutbox;
import com.j2ee.tour.model.Account;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.mockito.Mockito.*;

class SecurityMailDispatcherTest {
    @Test
    void disabledRecoveryMailsCheckFreshnessAfterCommit() {
        var mail = mock(EmailService.class);
        var fresh = mock(FreshEmailChangeDelivery.class);
        var account = new Account();
        account.setAccountId(7L);
        account.setAccountEmail("old@example.invalid");
        var dispatcher = new SecurityMailDispatcher(null, mail, new AfterCommitMailDispatcher(),
                mock(com.j2ee.tour.messaging.InAppEventOutbox.class));
        dispatcher.setFreshEmailChangeDelivery(fresh);
        TransactionSynchronizationManager.initSynchronization();
        try {
            dispatcher.dispatch(account, "PASSWORD_RESET", "reset");
            dispatcher.dispatch(account, "EMAIL_VERIFICATION", "verify");
            verifyNoInteractions(mail, fresh);
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(fresh).send(7L, "old@example.invalid", "PASSWORD_RESET", "reset");
            verify(fresh).send(7L, "old@example.invalid", "EMAIL_VERIFICATION", "verify");
            verifyNoInteractions(mail);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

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
        var fresh = mock(FreshEmailChangeDelivery.class);
        var account = new Account();
        account.setAccountId(7L);
        account.setAccountEmail("test@example.invalid");
        var dispatcher = new SecurityMailDispatcher(null, mail, new AfterCommitMailDispatcher(),
                mock(com.j2ee.tour.messaging.InAppEventOutbox.class));
        dispatcher.setFreshEmailChangeDelivery(fresh);
        TransactionSynchronizationManager.initSynchronization();
        try {
            dispatcher.dispatch(account, "EMAIL_VERIFICATION", "synthetic-token");
            verifyNoInteractions(mail);
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(fresh).send(7L, "test@example.invalid", "EMAIL_VERIFICATION", "synthetic-token");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
