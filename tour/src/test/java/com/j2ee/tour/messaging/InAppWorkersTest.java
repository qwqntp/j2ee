package com.j2ee.tour.messaging;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InAppWorkersTest {
    @Test
    void confirmedPublishCompletesOnlyItsOwnLeaseAndOutageReschedules() {
        var store = mock(InAppStore.class);
        var publisher = mock(JsonMessagePublisher.class);
        UUID first = UUID.randomUUID(), second = UUID.randomUUID(), lease = UUID.randomUUID();
        when(store.claim(lease)).thenReturn(List.of(first, second));
        doThrow(new AmqpException("offline")).when(publisher).publish("inapp", new InAppRelay.Event(1, second));
        new InAppRelay(store, publisher).relay(lease);
        verify(store).published(first, lease);
        verify(store).reschedule(second, lease);
        verify(store, never()).published(second, lease);
    }

    @Test
    void consumptionIsAtomicIdempotentAndUsesOnlyServerSideOutboxData() {
        var jdbc = mock(JdbcTemplate.class);
        UUID id = UUID.randomUUID();
        new InAppStore(jdbc).consume(id);
        verify(jdbc).update(contains("ON CONFLICT (event_id, recipient_id) DO NOTHING"), eq(id));
    }
}
