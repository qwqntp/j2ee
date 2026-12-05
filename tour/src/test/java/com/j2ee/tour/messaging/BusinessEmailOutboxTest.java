package com.j2ee.tour.messaging;

import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BusinessEmailOutboxTest {
    @Test
    void inAppEventIsQueuedEvenWhenOwnerHasNoEmail() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var inapp = mock(InAppEventOutbox.class);
        var booking = new Booking();
        booking.setBookingId(42L);
        new BusinessEmailOutbox(jdbc, inapp).enqueue(booking, "BOOKING_CREATED");
        verify(inapp).enqueueBooking(booking, "BOOKING_CREATED", "BOOKING_CREATED:42");
        verifyNoInteractions(jdbc);
    }
    @Test
    void enqueueRequiresAnExistingTransaction() throws Exception {
        var method = BusinessEmailOutbox.class.getMethod("enqueue", Booking.class, String.class);
        assertThat(method.getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
        assertThat(BusinessEmailOutbox.class.getMethod("enqueueDepartureReminder", Booking.class,
                LocalDateTime.class).getAnnotation(Transactional.class).propagation())
                .isEqualTo(Propagation.MANDATORY);
    }
    @Test
    void storesEventInCurrentTransactionUsingStableLogicalKey() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        BusinessEmailOutbox outbox = new BusinessEmailOutbox(jdbc, mock(InAppEventOutbox.class));
        Booking booking = new Booking();
        booking.setBookingId(42L);
        booking.setBookingCode("BK-test");
        booking.setBookingTotalAmount(new BigDecimal("120"));
        Account account = new Account();
        account.setAccountEmail("guest@example.invalid");
        booking.setAccount(account);
        outbox.enqueue(booking, "BOOKING_CREATED");
        verify(jdbc).update(contains("ON CONFLICT"), any(), eq("BOOKING_CREATED:42"),
                eq("BOOKING_CREATED"), eq("guest@example.invalid"), eq("BK-test"),
                eq(new BigDecimal("120")));
    }

    @Test
    void noRecipientDoesNotCreateDelivery() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        Booking booking = new Booking();
        booking.setBookingId(42L);
        new BusinessEmailOutbox(jdbc, mock(InAppEventOutbox.class)).enqueue(booking, "BOOKING_CREATED");
        verifyNoInteractions(jdbc);
    }

    @Test
    void departureReminderUsesDateSpecificStableKeyForBothChannels() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        InAppEventOutbox inapp = mock(InAppEventOutbox.class);
        BusinessEmailOutbox outbox = new BusinessEmailOutbox(jdbc, inapp);
        Booking booking = new Booking();
        booking.setBookingId(42L);
        booking.setBookingCode("BK-test");
        Account account = new Account();
        account.setAccountEmail("guest@example.invalid");
        booking.setAccount(account);
        LocalDateTime start = LocalDateTime.of(2026, 12, 6, 9, 0);

        outbox.enqueueDepartureReminder(booking, start);
        outbox.enqueueDepartureReminder(booking, start);

        verify(inapp, times(2)).enqueueBooking(booking, "DEPARTURE_REMINDER",
                "DEPARTURE_REMINDER:42:2026-12-06T09:00", start);
        verify(jdbc, times(2)).update(contains("ON CONFLICT (event_key) DO NOTHING"),
                any(), eq("DEPARTURE_REMINDER:42:2026-12-06T09:00"), eq("DEPARTURE_REMINDER"),
                eq("guest@example.invalid"), eq("BK-test"), isNull(), eq(42L), eq(start));
    }
}
