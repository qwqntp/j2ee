package com.j2ee.tour.messaging;

import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InAppEventOutboxTest {
    @Test
    void paymentFailureNotifiesOnlyOwnerAndUsesAttemptIdKey() {
        var jdbc = mock(JdbcTemplate.class);
        var booking = new Booking();
        booking.setBookingId(42L);
        var owner = new Account();
        owner.setAccountId(7L);
        booking.setAccount(owner);
        new InAppEventOutbox(jdbc).enqueueBooking(booking, "PAYMENT_FAILED", "PAYMENT_FAILED:22");
        verify(jdbc, never()).query(anyString(), any(RowMapper.class));
        verify(jdbc).update(contains("INSERT INTO inapp_notification_outbox"), any(), any(),
                eq("PAYMENT_FAILED:22"), eq(7L), eq("PAYMENT_FAILED"),
                anyString(), anyString(), eq("BOOKING"), eq(42L), eq("OWNER"));
    }
    @Test
    void passwordChangedUsesAccountAndTokenVersionAsEventIdentity() {
        var jdbc = mock(JdbcTemplate.class);
        var account = new Account();
        account.setAccountId(7L);
        account.setTokenVersion(4);
        new InAppEventOutbox(jdbc).enqueuePasswordChanged(account);
        verify(jdbc).update(contains("ON CONFLICT (event_key, recipient_id) DO NOTHING"),
                any(), any(), eq("PASSWORD_CHANGED:7:4"), eq(7L), eq("PASSWORD_CHANGED"),
                anyString(), anyString(), eq("ACCOUNT"), eq(7L), eq("OWNER"));
    }
    @Test
    void creationIncludesOwnerAndAuthorizedOperatorsWithoutEmailDependency() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(contains("ROLE_ADMIN"), any(RowMapper.class))).thenReturn(List.of(7L, 9L));
        var booking = new Booking();
        booking.setBookingId(42L);
        var owner = new Account();
        owner.setAccountId(7L);
        booking.setAccount(owner);
        new InAppEventOutbox(jdbc).enqueueBooking(booking, "BOOKING_CREATED", "BOOKING_CREATED:42");
        verify(jdbc, times(2)).update(contains("ON CONFLICT (event_key, recipient_id) DO NOTHING"),
                any(), any(), eq("BOOKING_CREATED:42"), any(Long.class), eq("BOOKING_CREATED"),
                anyString(), anyString(), eq("BOOKING"), eq(42L), anyString());
        assertThat(InAppEventOutbox.class.getMethod("enqueueBooking", Booking.class, String.class, String.class)
                .getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
    }

    @Test
    void confirmationDoesNotBroadcastToOperators() {
        var jdbc = mock(JdbcTemplate.class);
        var booking = new Booking();
        booking.setBookingId(42L);
        var owner = new Account();
        owner.setAccountId(7L);
        booking.setAccount(owner);
        new InAppEventOutbox(jdbc).enqueueBooking(booking, "BOOKING_CONFIRMED", "BOOKING_CONFIRMED:42");
        verify(jdbc, never()).query(anyString(), any(RowMapper.class));
        verify(jdbc).update(contains("INSERT INTO inapp_notification_outbox"), any(), any(), any(),
                eq(7L), eq("BOOKING_CONFIRMED"), anyString(), anyString(), eq("BOOKING"), eq(42L),
                eq("OWNER"));
    }

    @Test
    void paymentReminderIsOwnerOnlyAndUsesTheDeterministicReminderKey() {
        var jdbc = mock(JdbcTemplate.class);
        var booking = new Booking();
        booking.setBookingId(42L);
        var owner = new Account();
        owner.setAccountId(7L);
        booking.setAccount(owner);

        new InAppEventOutbox(jdbc).enqueueBooking(booking, "PAYMENT_DEADLINE_REMINDER",
                "PAYMENT_DEADLINE_REMINDER:42");

        verify(jdbc, never()).query(anyString(), any(RowMapper.class));
        verify(jdbc).update(contains("ON CONFLICT (event_key, recipient_id) DO NOTHING"),
                any(), any(), eq("PAYMENT_DEADLINE_REMINDER:42"), eq(7L),
                eq("PAYMENT_DEADLINE_REMINDER"), eq("Payment due soon"),
                eq("Your booking payment deadline is approaching."), eq("BOOKING"), eq(42L),
                eq("OWNER"));
    }
}
