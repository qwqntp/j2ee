package com.j2ee.tour.messaging;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SecurityClaimRecoveryTest {
    @Test
    void releaseFailureDoesNotLetRedeliveryAcknowledgeARecoverableClaim() {
        var store = mock(SecurityEmailStore.class);
        var delivery = mock(SecurityEmailDelivery.class);
        UUID id = UUID.randomUUID();
        when(store.beginPreparation(eq(id), any(UUID.class)))
                .thenReturn(SecurityEmailStore.Claim.ACQUIRED, SecurityEmailStore.Claim.BUSY,
                        SecurityEmailStore.Claim.ACQUIRED, SecurityEmailStore.Claim.COMPLETE);
        doThrow(new SecurityEmailPreSendException()).doNothing().when(delivery).deliver(eq(id), any(UUID.class));
        doThrow(new IllegalStateException("temporary database outage"))
                .doNothing().when(store).releasePreparation(eq(id), any(UUID.class));
        var consumer = new SecurityEmailConsumer(store, delivery);
        var event = new SecurityEmailRelay.Event(1, id);
        assertThatThrownBy(() -> consumer.handle(event)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> consumer.handle(event)).isInstanceOf(SecurityEmailPreSendException.class);
        consumer.handle(event);
        consumer.handle(event);
        verify(delivery, times(2)).deliver(eq(id), any(UUID.class));
        verify(store, never()).ambiguous(any(), any());
    }
}
