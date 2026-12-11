package com.j2ee.tour.service;

import com.j2ee.tour.dto.request.TourDepartureRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourGuideRepository;
import com.j2ee.tour.repository.TourRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TourDepartureCancelCascadeTest {

    private TourDepartureRepository departureRepository;
    private TourRepository tourRepository;
    private BookingRepository bookingRepository;
    private InvoiceService invoiceService;
    private BookingService bookingService;
    private EmailService emailService;
    private AfterCommitMailDispatcher mailDispatcher;
    private com.j2ee.tour.messaging.BusinessEmailOutbox outbox;
    private TourDepartureService departureService;

    private TourDeparture departure;
    private Tour tour;

    @BeforeEach
    void setUp() {
        departureRepository = mock(TourDepartureRepository.class);
        tourRepository = mock(TourRepository.class);
        bookingRepository = mock(BookingRepository.class);
        invoiceService = mock(InvoiceService.class);
        emailService = mock(EmailService.class);
        mailDispatcher = new AfterCommitMailDispatcher();
        outbox = mock(com.j2ee.tour.messaging.BusinessEmailOutbox.class);
        departureService = new TourDepartureService(departureRepository, tourRepository,
                bookingRepository, outbox,
                new GuideOverlapValidator(departureRepository, mock(TourGuideRepository.class)),
                invoiceService);
        bookingService = mock(BookingService.class);
        departureService.setBookingService(bookingService);

        tour = new Tour();
        tour.setTourId(1L);

        departure = new TourDeparture();
        departure.setDepartureId(5L);
        departure.setTour(tour);
        departure.setDepartureStartDate(LocalDateTime.now().plusDays(10));
        departure.setDepartureEndDate(LocalDateTime.now().plusDays(12));
        departure.setDepartureCapacity(10);
        departure.setDepartureBookedSlots(2);
        departure.setDeparturePrice(new BigDecimal("100.00"));
        departure.setDepartureStatus("OPEN");

        when(departureRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(departure));
        when(departureRepository.save(any(TourDeparture.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(tourRepository.findById(1L)).thenReturn(Optional.of(tour));
    }

    @Test
    void cancellingDepartureCancelsLiveBookingsWithoutReservingRefunds() {
        Account account = new Account();
        account.setAccountEmail("buyer@example.com");

        Booking paid = new Booking();
        paid.setBookingId(1L);
        paid.setBookingCode("BK-1");
        paid.setBookingStatus("PAID");
        paid.setAccount(account);

        Booking completed = new Booking();
        completed.setBookingId(2L);
        completed.setBookingCode("BK-2");
        completed.setBookingStatus("COMPLETED");

        when(bookingRepository.findBookingIdsByDepartureId(5L)).thenReturn(List.of(1L, 2L));
        when(bookingRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(paid));
        when(bookingRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(completed));

        departureService.update(5L, cancelledRequest());

        assertEquals("CANCELLED", departure.getDepartureStatus());
        assertEquals(0, departure.getDepartureBookedSlots());
        assertEquals("CANCELLED", paid.getBookingStatus());
        assertEquals("COMPLETED", completed.getBookingStatus());
        verify(outbox).enqueue(paid, "BOOKING_CANCELLED");
    }

    @Test
    void cascadeVoidsInvoicesOfCancelledBookingsOnly() {
        Booking paid = new Booking();
        paid.setBookingId(1L);
        paid.setBookingStatus("PAID");

        Booking confirmed = new Booking();
        confirmed.setBookingId(2L);
        confirmed.setBookingStatus("CONFIRMED");

        Booking completed = new Booking();
        completed.setBookingId(3L);
        completed.setBookingStatus("COMPLETED");

        when(bookingRepository.findBookingIdsByDepartureId(5L)).thenReturn(List.of(1L, 2L, 3L));
        when(bookingRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(paid));
        when(bookingRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(confirmed));
        when(bookingRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(completed));

        departureService.update(5L, cancelledRequest());

        verify(invoiceService).voidForBooking(1L);
        verify(invoiceService).voidForBooking(2L);
        verify(invoiceService, never()).voidForBooking(3L);
    }

    @Test
    void cancellationReleasesPromotionUsageForLiveBookingOnly() {
        Booking paid = new Booking();
        paid.setBookingId(1L);
        paid.setBookingStatus("PAID");
        Booking alreadyCancelled = new Booking();
        alreadyCancelled.setBookingId(2L);
        alreadyCancelled.setBookingStatus("CANCELLED");
        when(bookingRepository.findBookingIdsByDepartureId(5L)).thenReturn(List.of(1L, 2L));
        when(bookingRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(paid));
        when(bookingRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(alreadyCancelled));

        departureService.update(5L, cancelledRequest());

        verify(bookingService, times(1)).releasePromotionUsage(paid);
        verify(bookingService, never()).releasePromotionUsage(alreadyCancelled);
    }

    @Test
    void repeatedCancellationDoesNotDoubleReleasePromotionUsage() {
        Booking paid = new Booking();
        paid.setBookingId(1L);
        paid.setBookingStatus("PAID");
        Booking confirmed = new Booking();
        confirmed.setBookingId(2L);
        confirmed.setBookingStatus("CONFIRMED");
        when(bookingRepository.findBookingIdsByDepartureId(5L)).thenReturn(List.of(1L, 2L));
        when(bookingRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(paid));
        when(bookingRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(confirmed));

        departureService.update(5L, cancelledRequest());
        departureService.update(5L, cancelledRequest());

        verify(bookingService, times(1)).releasePromotionUsage(paid);
        verify(bookingService, times(1)).releasePromotionUsage(confirmed);
        verify(bookingService, times(2)).releasePromotionUsage(any());
    }

    @Test
    void cascadeEnqueuesCancellationWithinTransactionWithoutLegacySend() {
        Account account = new Account();
        account.setAccountEmail("buyer@example.com");

        Booking paid = new Booking();
        paid.setBookingId(1L);
        paid.setBookingCode("BK-1");
        paid.setBookingStatus("PAID");
        paid.setAccount(account);

        when(bookingRepository.findBookingIdsByDepartureId(5L)).thenReturn(List.of(1L));
        when(bookingRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(paid));

        TransactionSynchronizationManager.initSynchronization();
        try {
            departureService.update(5L, cancelledRequest());

            verify(outbox).enqueue(paid, "BOOKING_CANCELLED");
            verify(emailService, never()).sendBookingCancellation(any(), any());
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(emailService, never()).sendBookingCancellation(any(), any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void otherStatusUpdatesDoNotCascade() {
        TourDepartureRequest closed = new TourDepartureRequest(1L,
                departure.getDepartureStartDate(), departure.getDepartureEndDate(),
                10, null, new BigDecimal("100.00"), null, "CLOSED");

        departureService.update(5L, closed);

        assertEquals("CLOSED", departure.getDepartureStatus());
        verify(outbox, never()).enqueueRescheduled(any());
        verify(invoiceService, never()).voidForBooking(anyLong());
    }

    @Test
    void reschedulingNotifiesLiveBookingsButNotCancelledBookings() {
        Booking active = new Booking();
        active.setBookingId(1L);
        active.setBookingStatus("CONFIRMED");
        active.setBookingGuestCount(2);
        Booking cancelled = new Booking();
        cancelled.setBookingId(2L);
        cancelled.setBookingStatus("CANCELLED");
        cancelled.setBookingGuestCount(5);
        when(bookingRepository.findBookingIdsByDepartureId(5L)).thenReturn(List.of(1L, 2L));
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(active));
        when(bookingRepository.findById(2L)).thenReturn(Optional.of(cancelled));
        when(bookingRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(active));
        when(bookingRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(cancelled));
        TourDepartureRequest request = new TourDepartureRequest(1L,
                departure.getDepartureStartDate().plusDays(1), departure.getDepartureEndDate().plusDays(1),
                departure.getDepartureCapacity(), departure.getDepartureBookedSlots(),
                departure.getDeparturePrice(), null, "OPEN");
        departureService.update(5L, request);
        verify(outbox).enqueueRescheduled(active);
        verify(outbox, never()).enqueueRescheduled(cancelled);
    }

    private TourDepartureRequest cancelledRequest() {
        return new TourDepartureRequest(1L,
                departure.getDepartureStartDate(), departure.getDepartureEndDate(),
                10, null, new BigDecimal("100.00"), null, "CANCELLED");
    }
}
