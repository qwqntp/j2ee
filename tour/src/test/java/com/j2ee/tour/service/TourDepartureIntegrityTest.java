package com.j2ee.tour.service;

import com.j2ee.tour.dto.request.TourDepartureRequest;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourGuideRepository;
import com.j2ee.tour.repository.TourRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TourDepartureIntegrityTest {

    private TourDepartureRepository departureRepository;
    private TourRepository tourRepository;
    private BookingRepository bookingRepository;
    private TourDepartureService departureService;
    private TourDeparture departure;

    @BeforeEach
    void setUp() {
        departureRepository = mock(TourDepartureRepository.class);
        tourRepository = mock(TourRepository.class);
        bookingRepository = mock(BookingRepository.class);
        departureService = new TourDepartureService(departureRepository, tourRepository,
                bookingRepository, mock(com.j2ee.tour.messaging.BusinessEmailOutbox.class),
                new GuideOverlapValidator(departureRepository, mock(TourGuideRepository.class)),
                mock(InvoiceService.class));

        Tour tour = new Tour();
        tour.setTourId(1L);

        departure = new TourDeparture();
        departure.setDepartureId(5L);
        departure.setTour(tour);
        departure.setDepartureStartDate(LocalDateTime.now().plusDays(10));
        departure.setDepartureEndDate(LocalDateTime.now().plusDays(12));
        departure.setDepartureCapacity(10);
        departure.setDepartureBookedSlots(3);
        departure.setDeparturePrice(new BigDecimal("100.00"));
        departure.setDepartureStatus("OPEN");

        when(departureRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(departure));
        when(departureRepository.save(any(TourDeparture.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(tourRepository.findById(1L)).thenReturn(Optional.of(tour));
    }

    @Test
    void updateRejectsBookedSlotsBelowLiveBookings() {
        givenBookings(booking(1L, "PAID", 2), booking(2L, "PENDING", 1), booking(3L, "CANCELLED", 5));

        assertThrows(IllegalStateException.class, () -> departureService.update(5L,
                request(departure.getDepartureStartDate(), departure.getDepartureEndDate(), 10, 0, "OPEN")));

        assertEquals(3, departure.getDepartureBookedSlots());
    }

    @Test
    void updateRejectsBookedSlotsAboveLiveBookings() {
        givenBookings(booking(1L, "PAID", 2), booking(2L, "PENDING", 1));

        assertThrows(IllegalStateException.class, () -> departureService.update(5L,
                request(departure.getDepartureStartDate(), departure.getDepartureEndDate(), 10, 9, "OPEN")));

        assertEquals(3, departure.getDepartureBookedSlots());
    }

    @Test
    void updateAcceptsBookedSlotsMatchingLiveBookings() {
        departure.setDepartureBookedSlots(1);
        givenBookings(booking(1L, "PAID", 2), booking(2L, "CONFIRMED", 1), booking(3L, "CANCELLED", 4));

        var saved = departureService.update(5L,
                request(departure.getDepartureStartDate(), departure.getDepartureEndDate(), 10, 3, "OPEN"));

        assertEquals(3, saved.bookedSlots());
    }

    @Test
    void updateWithNullBookedSlotsDerivesLiveBookings() {
        departure.setDepartureBookedSlots(1);
        givenBookings(booking(1L, "PAID", 2), booking(2L, "PENDING", 1), booking(3L, "CANCELLED", 5));

        var saved = departureService.update(5L,
                request(departure.getDepartureStartDate(), departure.getDepartureEndDate(), 10, null, "OPEN"));

        assertEquals(3, saved.bookedSlots());
    }

    @Test
    void updateEchoingStoredValueBelowLiveRepairsToLive() {
        departure.setDepartureBookedSlots(1);
        givenBookings(booking(1L, "PAID", 2), booking(2L, "CONFIRMED", 1));

        var saved = departureService.update(5L,
                request(departure.getDepartureStartDate(), departure.getDepartureEndDate(), 10, 1, "OPEN"));

        assertEquals(3, saved.bookedSlots());
    }

    @Test
    void updateEchoingStoredValueAboveLiveIsRejected() {
        departure.setDepartureBookedSlots(5);
        givenBookings(booking(1L, "PAID", 2), booking(2L, "PENDING", 1));

        assertThrows(IllegalStateException.class, () -> departureService.update(5L,
                request(departure.getDepartureStartDate(), departure.getDepartureEndDate(), 10, 5, "OPEN")));

        assertEquals(5, departure.getDepartureBookedSlots());
    }

    @Test
    void cancellingWithLiveBookingsIgnoresClientBookedSlots() {
        Booking paid = booking(1L, "PAID", 2);
        givenBookings(paid, booking(2L, "PENDING", 1), booking(3L, "CANCELLED", 5));

        var saved = departureService.update(5L,
                request(departure.getDepartureStartDate(), departure.getDepartureEndDate(), 10, 0, "CANCELLED"));

        assertEquals(0, saved.bookedSlots());
        assertEquals("CANCELLED", saved.status());
        assertEquals("CANCELLED", paid.getBookingStatus());
    }

    @Test
    void updateRejectsCapacityBelowLiveBookings() {
        givenBookings(booking(1L, "PAID", 2), booking(2L, "PENDING", 1));

        assertThrows(IllegalStateException.class, () -> departureService.update(5L,
                request(departure.getDepartureStartDate(), departure.getDepartureEndDate(), 2, null, "OPEN")));
    }

    @Test
    void createRejectsClientSuppliedBookedSlots() {
        assertThrows(IllegalStateException.class, () -> departureService.create(
                request(LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(3), 10, 2, "OPEN")));
    }

    @Test
    void createRejectsPastStartDate() {
        assertThrows(IllegalStateException.class, () -> departureService.create(
                request(LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1), 10, 0, "OPEN")));
    }

    @Test
    void updateRejectsMovingDepartureIntoThePast() {
        LocalDateTime previousStart = departure.getDepartureStartDate();

        assertThrows(IllegalStateException.class, () -> departureService.update(5L,
                request(LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1), 10, null, "OPEN")));

        assertEquals(previousStart, departure.getDepartureStartDate());
    }

    @Test
    void updateAllowsHistoricalDepartureWithUnchangedDates() {
        departure.setDepartureStartDate(LocalDateTime.now().minusDays(10));
        departure.setDepartureEndDate(LocalDateTime.now().minusDays(8));

        var saved = departureService.update(5L, new TourDepartureRequest(1L,
                departure.getDepartureStartDate(), departure.getDepartureEndDate(),
                10, null, new BigDecimal("120.00"), "mp", "OPEN"));

        assertEquals(new BigDecimal("120.00"), saved.price());
        assertEquals(departure.getDepartureStartDate(), saved.startDate());
    }

    @Test
    void updateRejectsChangingHistoricalDepartureToOtherPastDates() {
        departure.setDepartureStartDate(LocalDateTime.now().minusDays(10));
        departure.setDepartureEndDate(LocalDateTime.now().minusDays(8));

        assertThrows(IllegalStateException.class, () -> departureService.update(5L,
                request(LocalDateTime.now().minusDays(9), LocalDateTime.now().minusDays(7), 10, null, "OPEN")));
    }

    @Test
    void updateAllowsHistoricalDepartureMovedToFuture() {
        departure.setDepartureStartDate(LocalDateTime.now().minusDays(10));
        departure.setDepartureEndDate(LocalDateTime.now().minusDays(8));
        LocalDateTime start = LocalDateTime.now().plusDays(20);
        LocalDateTime end = LocalDateTime.now().plusDays(22);

        var saved = departureService.update(5L, request(start, end, 10, null, "OPEN"));

        assertEquals(start, saved.startDate());
    }

    private void givenBookings(Booking... bookings) {
        when(bookingRepository.findBookingIdsByDepartureId(5L))
                .thenReturn(List.of(bookings).stream().map(Booking::getBookingId).toList());
        for (Booking booking : bookings) {
            when(bookingRepository.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
            when(bookingRepository.findByIdForUpdate(booking.getBookingId())).thenReturn(Optional.of(booking));
        }
    }

    private Booking booking(Long id, String status, int guestCount) {
        Booking booking = new Booking();
        booking.setBookingId(id);
        booking.setBookingStatus(status);
        booking.setBookingGuestCount(guestCount);
        return booking;
    }

    private TourDepartureRequest request(LocalDateTime start, LocalDateTime end, int capacity,
                                         Integer bookedSlots, String status) {
        return new TourDepartureRequest(1L, start, end, capacity, bookedSlots,
                new BigDecimal("100.00"), "mp", status);
    }
}
