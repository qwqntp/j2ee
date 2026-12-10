package com.j2ee.tour.messaging;

import java.util.List;
import java.util.UUID;
import com.j2ee.tour.service.BookingReminderEligibility;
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
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(id)))
                .thenReturn(List.of(new InAppStore.ReminderTarget("BOOKING_CREATED", 42L, 7L, null)));
        new InAppStore(jdbc, mock(BookingReminderEligibility.class)).consume(id);
        verify(jdbc).update(contains("ON CONFLICT (event_id, recipient_id) DO NOTHING"), eq(id));
    }

    @Test
    void staleReminderIsNotMaterializedAsAnInAppNotification() {
        var jdbc = mock(JdbcTemplate.class);
        var eligibility = mock(BookingReminderEligibility.class);
        UUID id = UUID.randomUUID();
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(id)))
                .thenReturn(List.of(new InAppStore.ReminderTarget("DEPARTURE_REMINDER", 42L, 7L,
                        java.time.LocalDateTime.of(2026, 12, 6, 9, 0))));
        when(eligibility.isEligibleForInApp(eq("DEPARTURE_REMINDER"), eq(42L), eq(7L), any()))
                .thenReturn(false);

        new InAppStore(jdbc, eligibility).consume(id);

        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
