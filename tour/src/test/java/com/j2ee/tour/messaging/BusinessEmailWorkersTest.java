package com.j2ee.tour.messaging;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BusinessEmailWorkersTest {
    @Test
    void relayCompletesOnlyConfirmedPublishesAndReschedulesFailures() {
        BusinessEmailStore store = mock(BusinessEmailStore.class);
        JsonMessagePublisher publisher = mock(JsonMessagePublisher.class);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID lease = UUID.randomUUID();
        when(store.claim(lease)).thenReturn(List.of(first, second));
        doThrow(new AmqpException("offline")).when(publisher)
                .publish("email", new BusinessEmailWorkers.EmailEvent(1, second));
        new BusinessEmailWorkers(store, publisher).relay(lease);
        verify(store).published(first, lease);
        verify(store, never()).published(second, lease);
        verify(store).reschedule(second, lease);
    }

    @Test
    void brokerRecoveryRepublishesSameEventAndDuplicateConsumptionSendsOnce() {
        BusinessEmailStore store = mock(BusinessEmailStore.class);
        JsonMessagePublisher publisher = mock(JsonMessagePublisher.class);
        BusinessEmailSender sender = mock(BusinessEmailSender.class);
        UUID id = UUID.randomUUID();
        UUID firstLease = UUID.randomUUID();
        UUID secondLease = UUID.randomUUID();
        var event = new BusinessEmailWorkers.EmailEvent(1, id);
        var delivery = new BusinessEmailStore.Delivery("BOOKING_CREATED", "guest@example.invalid", "BK", null);
        when(store.claim(firstLease)).thenReturn(List.of(id));
        when(store.claim(secondLease)).thenReturn(List.of(id));
        doThrow(new AmqpException("offline")).doNothing().when(publisher).publish("email", event);
        when(store.beginDelivery(id)).thenReturn(delivery).thenReturn(null);
        when(store.isReminderEligible(id)).thenReturn(true);
        var worker = new BusinessEmailWorkers(store, publisher);
        worker.relay(firstLease);
        worker.relay(secondLease);
        var consumer = new BusinessEmailConsumer(store, sender);
        consumer.handle(event);
        consumer.handle(event);
        verify(store).reschedule(id, firstLease);
        verify(store).published(id, secondLease);
        verify(publisher, times(2)).publish("email", event);
        verify(sender, times(1)).send(delivery);
        verify(store, times(1)).sent(id);
    }

    @Test
    void duplicateOrAmbiguousDeliveryDoesNotSendAgain() {
        BusinessEmailStore store = mock(BusinessEmailStore.class);
        BusinessEmailSender sender = mock(BusinessEmailSender.class);
        UUID id = UUID.randomUUID();
        when(store.beginDelivery(id)).thenReturn(null);
        when(store.isReminderEligible(id)).thenReturn(true);
        new BusinessEmailConsumer(store, sender).handle(new BusinessEmailWorkers.EmailEvent(1, id));
        verify(sender).ensureAvailable();
        verifyNoMoreInteractions(sender);
    }

    @Test
    void smtpFailureIsRecordedAsAmbiguousAndNotRetried() {
        BusinessEmailStore store = mock(BusinessEmailStore.class);
        BusinessEmailSender sender = mock(BusinessEmailSender.class);
        UUID id = UUID.randomUUID();
        var delivery = new BusinessEmailStore.Delivery("BOOKING_CREATED", "x@example.invalid", "BK", null);
        when(store.beginDelivery(id)).thenReturn(delivery);
        when(store.isReminderEligible(id)).thenReturn(true);
        doThrow(new IllegalStateException("smtp failed")).when(sender).send(delivery);
        new BusinessEmailConsumer(store, sender).handle(new BusinessEmailWorkers.EmailEvent(1, id));
        verify(store).ambiguous(id);
        verify(store, never()).sent(id);
    }

    @Test
    void successfulDeliveryIsMarkedSent() {
        BusinessEmailStore store = mock(BusinessEmailStore.class);
        BusinessEmailSender sender = mock(BusinessEmailSender.class);
        UUID id = UUID.randomUUID();
        var delivery = new BusinessEmailStore.Delivery("BOOKING_CANCELLED", "x@example.invalid", "BK", null);
        when(store.beginDelivery(id)).thenReturn(delivery);
        when(store.isReminderEligible(id)).thenReturn(true);
        new BusinessEmailConsumer(store, sender).handle(new BusinessEmailWorkers.EmailEvent(1, id));
        verify(sender).send(delivery);
        verify(store).sent(id);
    }

    @Test
    void unavailableSmtpBeforeAttemptPropagatesForBoundedRetry() {
        BusinessEmailStore store = mock(BusinessEmailStore.class);
        BusinessEmailSender sender = mock(BusinessEmailSender.class);
        UUID id = UUID.randomUUID();
        doThrow(new IllegalStateException("not configured")).when(sender).ensureAvailable();
        when(store.isReminderEligible(id)).thenReturn(true);
        assertThatThrownBy(() -> new BusinessEmailConsumer(store, sender)
                .handle(new BusinessEmailWorkers.EmailEvent(1, id))).isInstanceOf(IllegalStateException.class);
        verify(store, never()).beginDelivery(id);
    }

    @Test
    void staleReminderDoesNotReachMailSender() {
        BusinessEmailStore store = mock(BusinessEmailStore.class);
        BusinessEmailSender sender = mock(BusinessEmailSender.class);
        UUID id = UUID.randomUUID();
        when(store.isReminderEligible(id)).thenReturn(false);

        new BusinessEmailConsumer(store, sender).handle(new BusinessEmailWorkers.EmailEvent(1, id));

        verifyNoInteractions(sender);
        verify(store, never()).beginDelivery(id);
    }
}
