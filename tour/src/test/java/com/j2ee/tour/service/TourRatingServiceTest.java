package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.TourRatingRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TourRatingRepository;
import com.j2ee.tour.repository.TourRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.ArgumentCaptor;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TourRatingServiceTest {

    private static final LocalDateTime DEPARTURE_ENDED = LocalDateTime.of(2026, 11, 28, 10, 0);
    private static final LocalDateTime DEPARTURE_NOT_ENDED = LocalDateTime.of(2026, 12, 5, 10, 0);

    private TourRatingRepository ratings;
    private BookingRepository bookings;
    private TourRepository tours;
    private TourRatingService service;
    private AuthPrincipal principal;

    @BeforeEach
    void setUp() {
        ratings = mock(TourRatingRepository.class);
        bookings = mock(BookingRepository.class);
        tours = mock(TourRepository.class);
        service = new TourRatingService(ratings, bookings, tours,
                Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        principal = new AuthPrincipal(42L, "traveller", "USER");
        when(tours.findById(1L)).thenReturn(Optional.of(tour(1L)));
    }

    private Tour tour(long id) {
        Tour tour = new Tour();
        tour.setTourId(id);
        return tour;
    }

    private Booking booking(long departureTourId, String status, LocalDateTime departureEnd) {
        Account account = new Account();
        account.setAccountId(42L);
        TourDeparture departure = new TourDeparture();
        departure.setTour(tour(departureTourId));
        departure.setDepartureEndDate(departureEnd);
        Booking booking = new Booking();
        booking.setBookingId(9L);
        booking.setAccount(account);
        booking.setDeparture(departure);
        booking.setBookingStatus(status);
        return booking;
    }

    private void stubCompletedBooking(LocalDateTime departureEnd) {
        when(bookings.findById(9L))
                .thenReturn(Optional.of(booking(1L, "COMPLETED", departureEnd)));
        when(ratings.existsByBookingBookingId(9L)).thenReturn(false);
        when(ratings.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void nullPrincipalIsUnauthorized() {
        stubCompletedBooking(DEPARTURE_ENDED);

        ApiException error = assertThrows(ApiException.class, () -> service.create(
                1L, new TourRatingRequest(9L, 5, "Great"), null));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
    }

    @Test
    void nonexistentTourIsNotFound() {
        assertThrows(NoSuchElementException.class, () -> service.create(
                99L, new TourRatingRequest(9L, 5, "Great"), principal));
    }

    @Test
    void nonexistentBookingIsNotFound() {
        when(bookings.findById(9L)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> service.create(
                1L, new TourRatingRequest(9L, 5, "Great"), principal));
    }

    @Test
    void bookingFromAnotherTourIsBadRequest() {
        when(bookings.findById(9L))
                .thenReturn(Optional.of(booking(2L, "COMPLETED", DEPARTURE_ENDED)));

        ApiException error = assertThrows(ApiException.class, () -> service.create(
                1L, new TourRatingRequest(9L, 5, "Great"), principal));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
    }

    @Test
    void completedBookingBeforeDepartureEndsIsForbidden() {
        stubCompletedBooking(DEPARTURE_NOT_ENDED);

        ApiException error = assertThrows(ApiException.class, () -> service.create(
                1L, new TourRatingRequest(9L, 5, "Great"), principal));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
    }

    @Test
    void completedBookingAfterDepartureEndsCanBeRated() {
        stubCompletedBooking(DEPARTURE_ENDED);

        var created = service.create(1L, new TourRatingRequest(9L, 5, "Great"), principal);

        assertEquals("APPROVED", created.status());
        assertEquals(5, created.rating());
    }

    @Test
    void unknownStatusFilterIsBadRequest() {
        Pageable page = PageRequest.of(0, 10);
        when(ratings.findByRatingStatus(eq("BANANA"), eq(page)))
                .thenReturn(new PageImpl<>(List.of()));

        ApiException error = assertThrows(ApiException.class,
                () -> service.listAll(page, "BANANA", null));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
    }

    @Test
    void statusFilterIsCaseInsensitive() {
        Pageable page = PageRequest.of(0, 10);
        when(ratings.findByRatingStatus(eq("APPROVED"), eq(page)))
                .thenReturn(new PageImpl<>(List.of()));

        var result = service.listAll(page, "approved", null);

        assertThat(result.content()).isEmpty();
        verify(ratings).findByRatingStatus("APPROVED", page);
    }

    @Test
    void unknownSortPropertyOnPublicListIsBadRequest() {
        Pageable page = PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "accountPassword"));
        when(ratings.findByTourTourIdAndRatingStatus(eq(1L), eq("APPROVED"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        when(ratings.averageRatingApproved(1L)).thenReturn(null);

        ApiException error = assertThrows(ApiException.class, () -> service.list(1L, page));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
    }

    @Test
    void allowedSortPropertyOnPublicListIsAccepted() {
        Pageable page = PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "ratingValue"));
        when(ratings.findByTourTourIdAndRatingStatus(eq(1L), eq("APPROVED"), eq(page)))
                .thenReturn(new PageImpl<>(List.of()));
        when(ratings.averageRatingApproved(1L)).thenReturn(5.0);

        var result = service.list(1L, page);

        assertEquals(0, result.ratingCount());
    }

    @Test
    void unknownSortPropertyOnAdminListIsBadRequest() {
        Pageable page = PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "bogusProperty"));
        when(ratings.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        assertThatThrownBy(() -> service.listAll(page, null, null))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertEquals(HttpStatus.BAD_REQUEST, error.getStatus()));
    }

    @Test
    void explicitNullSortPropertyIsNotUsed() {
        // Unsorted requests use the default newest-first sort.
        Pageable page = PageRequest.of(0, 5);
        when(ratings.findByTourTourIdAndRatingStatus(eq(1L), eq("APPROVED"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        when(ratings.averageRatingApproved(anyLong())).thenReturn(null);

        var result = service.list(1L, page);

        assertThat(result.content()).isEmpty();
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(ratings).findByTourTourIdAndRatingStatus(eq(1L), eq("APPROVED"), captor.capture());
        assertThat(captor.getValue().getSort())
                .extracting(Sort.Order::getProperty, Sort.Order::getDirection)
                .containsExactly(
                        org.assertj.core.api.Assertions.tuple("ratingCreatedAt", Sort.Direction.DESC),
                        org.assertj.core.api.Assertions.tuple("ratingId", Sort.Direction.DESC));
    }
}
