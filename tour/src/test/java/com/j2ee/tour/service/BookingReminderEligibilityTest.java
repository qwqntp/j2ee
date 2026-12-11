package com.j2ee.tour.service;

import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BookingReminderEligibilityTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 5, 7, 0);
    private final BookingRepository bookings = mock(BookingRepository.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-05T00:00:00Z"),
            ZoneId.of("Asia/Ho_Chi_Minh"));
    private final BookingReminderEligibility eligibility =
            new BookingReminderEligibility(bookings, payments, clock, 30, 15, 24);

    @Test
    void acceptsUnpaidPendingBookingInsideReminderWindow() {
        Booking booking = booking(1L, "PENDING", NOW.minusMinutes(15));
        when(bookings.findByIdForUpdate(1L)).thenReturn(Optional.of(booking));
        when(payments.sumSuccessfulPayments(1L)).thenReturn(BigDecimal.ZERO);
        when(payments.existsUnresolvedVnpayAttempt(eq(1L), any())).thenReturn(false);

        assertTrue(eligibility.findEligiblePaymentBooking(1L).isPresent());
    }

    @Test
    void suppressesPaidExpiredAndUnresolvedVnpayPaymentReminders() {
        Booking paid = booking(1L, "PAID", NOW.minusMinutes(15));
        when(bookings.findByIdForUpdate(1L)).thenReturn(Optional.of(paid));
        assertTrue(eligibility.findEligiblePaymentBooking(1L).isEmpty());

        Booking expired = booking(2L, "PENDING", NOW.minusMinutes(31));
        when(bookings.findByIdForUpdate(2L)).thenReturn(Optional.of(expired));
        assertTrue(eligibility.findEligiblePaymentBooking(2L).isEmpty());

        Booking unresolved = booking(3L, "PENDING", NOW.minusMinutes(15));
        when(bookings.findByIdForUpdate(3L)).thenReturn(Optional.of(unresolved));
        when(payments.sumSuccessfulPayments(3L)).thenReturn(BigDecimal.ZERO);
        when(payments.existsUnresolvedVnpayAttempt(eq(3L), any())).thenReturn(true);
        assertTrue(eligibility.findEligiblePaymentBooking(3L).isEmpty());
    }

    @Test
    void allowsPartialBalanceButSuppressesReminderWhenFullySettledOrTooEarly() {
        Booking booking = booking(1L, "PENDING", NOW.minusMinutes(15));
        when(bookings.findByIdForUpdate(1L)).thenReturn(Optional.of(booking));
        when(payments.sumSuccessfulPayments(1L)).thenReturn(new BigDecimal("25.00"));
        when(payments.existsUnresolvedVnpayAttempt(eq(1L), any())).thenReturn(false);

        assertTrue(eligibility.findEligiblePaymentBooking(1L).isPresent());

        when(payments.sumSuccessfulPayments(1L)).thenReturn(new BigDecimal("100.00"));
        assertTrue(eligibility.findEligiblePaymentBooking(1L).isEmpty());

        Booking tooEarly = booking(2L, "PENDING", NOW.minusMinutes(5));
        when(bookings.findByIdForUpdate(2L)).thenReturn(Optional.of(tooEarly));
        assertTrue(eligibility.findEligiblePaymentBooking(2L).isEmpty());
    }

    @Test
    void suppressesReminderAtTheDeadline() {
        Booking booking = booking(1L, "PENDING", NOW.minusMinutes(30));
        when(bookings.findByIdForUpdate(1L)).thenReturn(Optional.of(booking));

        assertTrue(eligibility.findEligiblePaymentBooking(1L).isEmpty());
        verifyNoInteractions(payments);
    }

    @Test
    void acceptsOnlyCurrentConfirmedFutureDepartureWithinLeadWindow() {
        Booking booking = booking(1L, "CONFIRMED", NOW.minusDays(2));
        TourDeparture departure = new TourDeparture();
        departure.setDepartureStatus("OPEN");
        departure.setDepartureStartDate(NOW.plusHours(12));
        booking.setDeparture(departure);
        when(bookings.findByIdForUpdate(1L)).thenReturn(Optional.of(booking));

        assertTrue(eligibility.isEligibleForInApp("DEPARTURE_REMINDER", 1L, 7L,
                departure.getDepartureStartDate()));
        assertFalse(eligibility.isEligibleForInApp("DEPARTURE_REMINDER", 1L, 8L,
                departure.getDepartureStartDate()));
        assertFalse(eligibility.isEligibleForInApp("DEPARTURE_REMINDER", 1L, 7L,
                departure.getDepartureStartDate().minusHours(1)));
    }

    @Test
    void suppressesCancelledOrPastDepartureReminders() {
        Booking cancelled = booking(1L, "CANCELLED", NOW.minusDays(2));
        TourDeparture departure = new TourDeparture();
        departure.setDepartureStatus("CANCELLED");
        departure.setDepartureStartDate(NOW.plusHours(1));
        cancelled.setDeparture(departure);
        when(bookings.findByIdForUpdate(1L)).thenReturn(Optional.of(cancelled));
        assertFalse(eligibility.isEligibleForInApp("DEPARTURE_REMINDER", 1L, 7L,
                departure.getDepartureStartDate()));

        Booking past = booking(2L, "CONFIRMED", NOW.minusDays(2));
        departure.setDepartureStatus("OPEN");
        departure.setDepartureStartDate(NOW.minusMinutes(1));
        past.setDeparture(departure);
        when(bookings.findByIdForUpdate(2L)).thenReturn(Optional.of(past));
        assertFalse(eligibility.isEligibleForInApp("DEPARTURE_REMINDER", 2L, 7L,
                departure.getDepartureStartDate()));
    }

    @Test
    void departureEmailRequiresTheCurrentOwnerAddressAndDate() {
        Booking booking = booking(1L, "CONFIRMED", NOW.minusDays(2));
        LocalDateTime start = NOW.plusHours(12);
        booking.getDeparture().setDepartureStartDate(start);
        when(bookings.findByIdForUpdate(1L)).thenReturn(Optional.of(booking));

        assertTrue(eligibility.isEligibleForEmail("DEPARTURE_REMINDER", 1L,
                "traveller@example.invalid", start));
        assertFalse(eligibility.isEligibleForEmail("DEPARTURE_REMINDER", 1L,
                "old-address@example.invalid", start));
        assertFalse(eligibility.isEligibleForEmail("DEPARTURE_REMINDER", 1L,
                "traveller@example.invalid", start.plusMinutes(1)));
    }

    private static Booking booking(Long id, String status, LocalDateTime createdAt) {
        Booking booking = new Booking();
        booking.setBookingId(id);
        booking.setBookingStatus(status);
        booking.setBookingCreatedAt(createdAt);
        booking.setBookingTotalAmount(new BigDecimal("100.00"));
        Account account = new Account();
        account.setAccountId(7L);
        account.setAccountEmail("traveller@example.invalid");
        booking.setAccount(account);
        TourDeparture departure = new TourDeparture();
        departure.setDepartureStatus("OPEN");
        departure.setDepartureStartDate(NOW.plusDays(2));
        booking.setDeparture(departure);
        return booking;
    }
}
