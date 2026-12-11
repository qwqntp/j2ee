package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.TravelerRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Traveler;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TravelerRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TravelerServiceTest {

    private TravelerRepository travelerRepository;
    private BookingRepository bookingRepository;
    private TravelerService travelerService;
    private Clock clock;

    private Booking booking;

    @BeforeEach
    void setUp() {
        travelerRepository = mock(TravelerRepository.class);
        bookingRepository = mock(BookingRepository.class);
        clock = Clock.fixed(Instant.parse("2026-11-05T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        travelerService = new TravelerService(travelerRepository, bookingRepository, clock);

        Account account = new Account();
        account.setAccountId(10L);
        account.setUsername("alice");
        account.setAccountEmail("alice@example.com");

        booking = new Booking();
        booking.setBookingId(30L);
        booking.setAccount(account);
        booking.setBookingGuestCount(1);

        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));
        when(travelerRepository.save(any(Traveler.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Traveler traveler(long id, String name, LocalDate dateOfBirth) {
        Traveler traveler = new Traveler();
        traveler.setTravelerId(id);
        traveler.setBooking(booking);
        traveler.setTravelerName(name);
        traveler.setTravelerDateOfBirth(dateOfBirth);
        return traveler;
    }

    @Test
    void createRejectsFutureDateOfBirth() {
        ApiException exception = assertThrows(ApiException.class, () -> travelerService.create(
                new TravelerRequest(30L, "Alice", LocalDate.now(clock).plusDays(1), null, null)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(bookingRepository, never()).findByIdForUpdate(any());
        verify(travelerRepository, never()).save(any());
    }

    @Test
    void updateRejectsFutureDateOfBirth() {
        ApiException exception = assertThrows(ApiException.class, () -> travelerService.update(5L,
                new TravelerRequest(30L, "Alice", LocalDate.now(clock).plusDays(1), null, null)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(travelerRepository, never()).save(any());
    }

    @Test
    void travelerRequestRejectsFutureDateOfBirthAtValidation() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

        // @PastOrPresent compares against the validator system date, not the service clock.
        var violations = validator.validate(new TravelerRequest(30L, "Alice",
                LocalDate.now().plusDays(1), null, null));

        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("dateOfBirth")));
    }

    @Test
    void createRejectsWhenBookingAlreadyAtGuestCountWithRealTravelers() {
        when(travelerRepository.findByBookingBookingId(30L))
                .thenReturn(List.of(traveler(5L, "Bob", LocalDate.of(1990, 1, 1))));

        ApiException exception = assertThrows(ApiException.class, () -> travelerService.create(
                new TravelerRequest(30L, "Carol", null, null, null)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(travelerRepository, never()).save(any());
    }

    @Test
    void createFillsPlaceholderWithoutExceedingGuestCount() {
        Traveler placeholder = traveler(5L, "alice", null);
        placeholder.setTravelerEmail("alice@example.com");
        when(travelerRepository.findByBookingBookingId(30L)).thenReturn(List.of(placeholder));

        var response = travelerService.create(
                new TravelerRequest(30L, "Real Guest", LocalDate.of(1995, 5, 5), "FEMALE", "ID9"));

        assertEquals("Real Guest", response.name());
        ArgumentCaptor<Traveler> captor = ArgumentCaptor.forClass(Traveler.class);
        verify(travelerRepository).save(captor.capture());
        assertSame(placeholder, captor.getValue());
    }

    @Test
    void createAddsTravelerBelowGuestCount() {
        booking.setBookingGuestCount(2);
        when(travelerRepository.findByBookingBookingId(30L))
                .thenReturn(List.of(traveler(5L, "Bob", LocalDate.of(1990, 1, 1))));

        var response = travelerService.create(
                new TravelerRequest(30L, "Carol", LocalDate.of(1992, 2, 2), "FEMALE", "ID2"));

        assertEquals("Carol", response.name());
        ArgumentCaptor<Traveler> captor = ArgumentCaptor.forClass(Traveler.class);
        verify(travelerRepository).save(captor.capture());
        assertEquals("Carol", captor.getValue().getTravelerName());
    }

    @Test
    void updateWithinFullBookingStillAllowed() {
        Traveler existing = traveler(5L, "Bob", LocalDate.of(1990, 1, 1));
        when(travelerRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(travelerRepository.findByBookingBookingId(30L)).thenReturn(List.of(existing));

        var response = travelerService.update(5L,
                new TravelerRequest(30L, "Bob Updated", LocalDate.of(1990, 1, 2), "MALE", "ID1"));

        assertEquals("Bob Updated", response.name());
    }
}
