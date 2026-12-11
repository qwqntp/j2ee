package com.j2ee.tour.service;

import com.j2ee.tour.messaging.InAppEventOutbox;
import com.j2ee.tour.messaging.SecurityEmailOutbox;
import com.j2ee.tour.model.Account;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.mockito.Mockito.*;

class EmailChangeMailDispatchTest {
    @Test
    void rabbitEnabledEnqueuesBothTokenAndOldAddressNotice() {
        var outbox = mock(SecurityEmailOutbox.class);
        var mail = mock(EmailService.class);
        var dispatcher = new SecurityMailDispatcher(outbox, mail, new AfterCommitMailDispatcher(),
                mock(InAppEventOutbox.class));
        var account = new Account();
        account.setAccountId(1L);
        dispatcher.emailChangeToken(account, "new@example.com", AuthTokenService.EMAIL_CHANGE, "token");
        dispatcher.emailChanged(1L, "old@example.com");
        verify(outbox).enqueue(1L, "new@example.com", AuthTokenService.EMAIL_CHANGE, "token");
        verify(outbox).enqueueEmailChanged(1L, "old@example.com");
        verifyNoInteractions(mail);
    }

    @Test
    void rabbitDisabledDefersFreshnessCheckedDeliveryAndOldNoticeUntilCommit() {
        var mail = mock(EmailService.class);
        var fresh = mock(FreshEmailChangeDelivery.class);
        var dispatcher = new SecurityMailDispatcher(null, mail, new AfterCommitMailDispatcher(),
                mock(InAppEventOutbox.class));
        dispatcher.setFreshEmailChangeDelivery(fresh);
        var account = new Account();
        account.setAccountId(1L);
        TransactionSynchronizationManager.initSynchronization();
        try {
            dispatcher.emailChangeToken(account, "new@example.com", AuthTokenService.EMAIL_CHANGE, "token");
            dispatcher.emailChanged(1L, "old@example.com");
            verifyNoInteractions(mail, fresh);
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(fresh).send(1L, "new@example.com", AuthTokenService.EMAIL_CHANGE, "token");
            verify(mail).sendSecurityEmailNow("EMAIL_CHANGED", "old@example.com", null);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
