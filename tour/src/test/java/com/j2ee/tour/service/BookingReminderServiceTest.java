package com.j2ee.tour.service;

import com.j2ee.tour.messaging.BusinessEmailOutbox;
import com.j2ee.tour.messaging.InAppEventOutbox;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.TourDeparture;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class BookingReminderServiceTest {
    private final BookingReminderEligibility eligibility = mock(BookingReminderEligibility.class);
    private final InAppEventOutbox inApp = mock(InAppEventOutbox.class);
    private final BusinessEmailOutbox email = mock(BusinessEmailOutbox.class);
    private final BookingReminderService service =
            new BookingReminderService(eligibility, inApp, email);

    @Test
    void paymentReminderUsesStableOwnerOnlyEventKey() {
        Booking booking = booking(42L);
        when(eligibility.findEligiblePaymentBooking(42L)).thenReturn(Optional.of(booking));

        assertThat(service.schedulePaymentReminder(42L)).isTrue();

        verify(inApp).enqueueBooking(booking, "PAYMENT_DEADLINE_REMINDER",
                "PAYMENT_DEADLINE_REMINDER:42");
        verifyNoInteractions(email);
    }

    @Test
    void departureReminderUsesDateVersionedKeyAndSharedEmailOutbox() {
        Booking booking = booking(42L);
        LocalDateTime start = LocalDateTime.of(2026, 12, 6, 9, 0);
        booking.getDeparture().setDepartureStartDate(start);
        when(eligibility.findEligibleDepartureBooking(42L)).thenReturn(Optional.of(booking));

        assertThat(service.scheduleDepartureReminder(42L)).isTrue();

        verify(email).enqueueDepartureReminder(booking, start);
        verifyNoInteractions(inApp);
    }

    @Test
    void ineligibleBookingDoesNotCreateOutboxEvents() {
        when(eligibility.findEligiblePaymentBooking(42L)).thenReturn(Optional.empty());
        when(eligibility.findEligibleDepartureBooking(42L)).thenReturn(Optional.empty());

        assertThat(service.schedulePaymentReminder(42L)).isFalse();
        assertThat(service.scheduleDepartureReminder(42L)).isFalse();
        verifyNoInteractions(inApp, email);
    }

    @Test
    void eachSchedulingOperationJoinsTheCallerTransaction() throws Exception {
        assertThat(BookingReminderService.class.getMethod("schedulePaymentReminder", Long.class)
                .getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.REQUIRED);
        assertThat(BookingReminderService.class.getMethod("scheduleDepartureReminder", Long.class)
                .getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.REQUIRED);
    }

    private static Booking booking(Long id) {
        Booking booking = new Booking();
        booking.setBookingId(id);
        booking.setBookingCode("BK-" + id);
        Account account = new Account();
        account.setAccountId(7L);
        account.setAccountEmail("traveller@example.invalid");
        booking.setAccount(account);
        TourDeparture departure = new TourDeparture();
        departure.setDepartureStartDate(LocalDateTime.of(2026, 12, 6, 9, 0));
        booking.setDeparture(departure);
        return booking;
    }
}
