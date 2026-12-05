package com.j2ee.tour.messaging;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;

class SecurityEmailWorkersTest {
    @Test
    void pollingRecoversExpiredPreparationClaimsBeforePublishing() {
        var store = mock(SecurityEmailStore.class);
        var worker = new SecurityEmailRelay(store, mock(JsonMessagePublisher.class));
        worker.poll();
        var order = inOrder(store);
        order.verify(store).requeueExpiredPreparations();
        order.verify(store).claim(any());
    }
    @Test
    void relayRetriesUnconfirmedEventWithSameId() {
        var store = mock(SecurityEmailStore.class);
        var publisher = mock(JsonMessagePublisher.class);
        var worker = new SecurityEmailRelay(store, publisher);
        UUID event = UUID.randomUUID(), first = UUID.randomUUID(), second = UUID.randomUUID();
        when(store.claim(first)).thenReturn(List.of(event));
        when(store.claim(second)).thenReturn(List.of(event));
        var payload = new SecurityEmailRelay.Event(1, event);
        doThrow(new AmqpException("offline")).doNothing().when(publisher).publish("security", payload);
        worker.relay(first);
        worker.relay(second);
        verify(store).reschedule(event, first);
        verify(store).published(event, second);
        verify(publisher, times(2)).publish("security", payload);
    }

    @Test
    void duplicateDeliveryIsNotSentAgain() {
        var store = mock(SecurityEmailStore.class);
        var sender = mock(SecurityEmailDelivery.class);
        UUID id = UUID.randomUUID();
        when(store.beginPreparation(eq(id), any())).thenReturn(SecurityEmailStore.Claim.ACQUIRED, SecurityEmailStore.Claim.COMPLETE);
        var consumer = new SecurityEmailConsumer(store, sender);
        consumer.handle(new SecurityEmailRelay.Event(1, id));
        consumer.handle(new SecurityEmailRelay.Event(1, id));
        verify(sender).deliver(eq(id), any());
    }

    @Test
    void deliveryFailureIsAmbiguousAndNotRethrownForRetry() {
        var store = mock(SecurityEmailStore.class);
        var sender = mock(SecurityEmailDelivery.class);
        UUID id = UUID.randomUUID();
        when(store.beginPreparation(eq(id), any())).thenReturn(SecurityEmailStore.Claim.ACQUIRED);
        doThrow(new IllegalStateException("synthetic failure")).when(sender).deliver(eq(id), any());
        new SecurityEmailConsumer(store, sender).handle(new SecurityEmailRelay.Event(1, id));
        verify(store).ambiguous(eq(id), any());
    }

    @Test
    void provenPreSendFailureReleasesClaimAndPropagatesForRetry() {
        var store = mock(SecurityEmailStore.class);
        var sender = mock(SecurityEmailDelivery.class);
        UUID id = UUID.randomUUID();
        when(store.beginPreparation(eq(id), any())).thenReturn(SecurityEmailStore.Claim.ACQUIRED);
        doThrow(new SecurityEmailPreSendException()).when(sender).deliver(eq(id), any());
        assertThatThrownBy(() -> new SecurityEmailConsumer(store, sender)
                .handle(new SecurityEmailRelay.Event(1, id)))
                .isInstanceOf(SecurityEmailPreSendException.class);
        verify(store).releasePreparation(eq(id), any());
        verify(store, never()).ambiguous(any(), any());
    }
}
