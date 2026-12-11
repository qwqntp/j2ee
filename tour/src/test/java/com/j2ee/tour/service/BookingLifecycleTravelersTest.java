package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.BookingTravelerRequest;
import com.j2ee.tour.dto.request.BookingUpdateRequest;
import com.j2ee.tour.dto.request.CreateBookingRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Promotion;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.model.Traveler;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.InvoiceRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.PromotionRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TravelerRepository;
import com.j2ee.tour.security.AuthPrincipal;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingLifecycleTravelersTest {

    private BookingRepository bookingRepository;
    private TourDepartureRepository departureRepository;
    private AccountRepository accountRepository;
    private PromotionRepository promotionRepository;
    private PaymentRepository paymentRepository;
    private InvoiceRepository invoiceRepository;
    private InvoiceService invoiceService;
    private TravelerRepository travelerRepository;
    private com.j2ee.tour.messaging.BusinessEmailOutbox outbox;
    private BookingService bookingService;
    private Clock clock;

    private Account account;
    private Booking booking;
    private TourDeparture departure;

    @BeforeEach
    void setUp() {
        bookingRepository = mock(BookingRepository.class);
        departureRepository = mock(TourDepartureRepository.class);
        accountRepository = mock(AccountRepository.class);
        promotionRepository = mock(PromotionRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        invoiceRepository = mock(InvoiceRepository.class);
        invoiceService = mock(InvoiceService.class);
        travelerRepository = mock(TravelerRepository.class);
        outbox = mock(com.j2ee.tour.messaging.BusinessEmailOutbox.class);
        clock = Clock.fixed(Instant.parse("2026-11-05T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        bookingService = new BookingService(bookingRepository, departureRepository, accountRepository,
                promotionRepository, paymentRepository, invoiceRepository, invoiceService,
                travelerRepository, outbox, clock, true, 20, 24);

        account = new Account();
        account.setAccountId(10L);
        account.setUsername("alice");
        account.setAccountEmail("alice@example.com");
        account.setEmailVerified(1);

        departure = new TourDeparture();
        departure.setDepartureId(20L);
        departure.setDepartureStatus("OPEN");
        departure.setDepartureStartDate(LocalDateTime.now(clock).plusDays(2));
        departure.setDepartureEndDate(LocalDateTime.now(clock).plusDays(4));
        departure.setDepartureCapacity(10);
        departure.setDepartureBookedSlots(0);
        departure.setDeparturePrice(new BigDecimal("500.00"));

        booking = new Booking();
        booking.setBookingId(30L);
        booking.setBookingCode("BK-20261105-0001");
        booking.setAccount(account);
        booking.setDeparture(departure);
        booking.setBookingGuestCount(2);
        booking.setBookingUnitPrice(new BigDecimal("500.00"));
        booking.setBookingSubtotal(new BigDecimal("1000.00"));
        booking.setBookingDiscountAmount(BigDecimal.ZERO);
        booking.setBookingTotalAmount(new BigDecimal("1000.00"));
        booking.setBookingStatus("PENDING");
        booking.setBookingCreatedAt(LocalDateTime.now(clock));

        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(departureRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(departure));
        when(accountRepository.findById(10L)).thenReturn(Optional.of(account));
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(BigDecimal.ZERO);
        when(travelerRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        when(promotionRepository.save(any(Promotion.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private AuthPrincipal user() {
        return new AuthPrincipal(10L, "alice", "ROLE_USER");
    }

    private AuthPrincipal admin() {
        return new AuthPrincipal(99L, "admin", "ROLE_ADMIN");
    }

    private Promotion promotion(String percentage, int usedCount) {
        Promotion promotion = new Promotion();
        promotion.setPromotionId(40L);
        promotion.setPromotionName("Promo");
        promotion.setPromotionCode("FREE");
        promotion.setPromotionActive(true);
        promotion.setDiscountPercentage(new BigDecimal(percentage));
        promotion.setStartDate(LocalDate.of(2026, 11, 1));
        promotion.setEndDate(LocalDate.of(2026, 11, 30));
        promotion.setPromotionUsedCount(usedCount);
        return promotion;
    }

    @Test
    void createWithoutTravelersCreatesPlaceholderRowsPerGuest() {
        var response = bookingService.create(new CreateBookingRequest(20L, 2, "note"), user());

        assertEquals(2, response.travelers().size());
        assertEquals("alice", response.travelers().get(0).name());
        assertEquals("alice@example.com", response.travelers().get(1).email());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Traveler>> captor = ArgumentCaptor.forClass(List.class);
        verify(travelerRepository).saveAll(captor.capture());
        assertEquals(2, captor.getValue().size());
    }

    @Test
    void createWithEmptyTravelerListCreatesPlaceholderRowsPerGuest() {
        var response = bookingService.create(
                new CreateBookingRequest(20L, 1, "note", List.of(), null), user());

        assertEquals(1, response.travelers().size());
        verify(travelerRepository).saveAll(anyList());
    }

    @Test
    void createRejectsFutureTravelerDateOfBirth() {
        ApiException exception = assertThrows(ApiException.class, () -> bookingService.create(
                new CreateBookingRequest(20L, 1, "note",
                        List.of(new BookingTravelerRequest("Alice", null, null,
                                LocalDate.now(clock).plusDays(1), null, null)), null),
                user()));

        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(bookingRepository, never()).save(any());
        verify(departureRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void bookingTravelerRequestRejectsFutureDateOfBirthAtValidation() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

        // @PastOrPresent compares against the validator system date, not the service clock.
        var violations = validator.validate(new BookingTravelerRequest("Alice", null, null,
                LocalDate.now().plusDays(1), null, null));

        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("dateOfBirth")));
    }

    @Test
    void adminUpdateToCompletedBeforeTripEndRejected() {
        booking.setBookingStatus("CONFIRMED");
        departure.setDepartureEndDate(LocalDateTime.now(clock).plusDays(1));

        ApiException exception = assertThrows(ApiException.class, () -> bookingService.update(30L,
                new BookingUpdateRequest(null, null, null, "COMPLETED"), admin()));

        assertEquals(org.springframework.http.HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Trip has not finished yet", exception.getMessage());
        assertEquals("CONFIRMED", booking.getBookingStatus());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void adminUpdateToCompletedAfterTripEndAllowed() {
        booking.setBookingStatus("CONFIRMED");
        departure.setDepartureEndDate(LocalDateTime.now(clock).minusDays(1));

        var response = bookingService.update(30L,
                new BookingUpdateRequest(null, null, null, "COMPLETED"), admin());

        assertEquals("COMPLETED", response.status());
    }

    @Test
    void zeroTotalBookingIsPaidWithInvoiceAtCreate() {
        when(promotionRepository.findByPromotionCodeIgnoreCaseForUpdate("FREE"))
                .thenReturn(Optional.of(promotion("100", 0)));

        var response = bookingService.create(
                new CreateBookingRequest(20L, 1, "note", null, "FREE"), user());

        assertEquals("PAID", response.status());
        assertEquals(BigDecimal.ZERO.setScale(2), response.totalAmount());
        ArgumentCaptor<Booking> captor = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(captor.capture());
        assertEquals("PAID", captor.getValue().getBookingStatus());
        verify(invoiceService).createForPaidBooking(captor.getValue());
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(outbox);
        inOrder.verify(outbox).enqueue(captor.getValue(), "BOOKING_CREATED");
        inOrder.verify(outbox).enqueue(captor.getValue(), "PAYMENT_SUCCEEDED");
    }

    @Test
    void normalPendingCreateEnqueuesOnlyBookingCreated() {
        var response = bookingService.create(new CreateBookingRequest(20L, 1, "note"), user());

        assertEquals("PENDING", response.status());
        verify(outbox, times(1)).enqueue(any(Booking.class), eq("BOOKING_CREATED"));
        verify(outbox, never()).enqueue(any(Booking.class), eq("PAYMENT_SUCCEEDED"));
    }

    @Test
    void confirmZeroTotalPendingBookingSettlesInvoiceAndConfirms() {
        booking.setBookingStatus("PENDING");
        booking.setBookingDiscountAmount(new BigDecimal("1000.00"));
        booking.setBookingTotalAmount(BigDecimal.ZERO.setScale(2));

        var response = bookingService.confirm(30L, user());

        assertEquals("CONFIRMED", response.status());
        verify(invoiceService).createForPaidBooking(booking);
        verify(outbox).enqueue(booking, "PAYMENT_SUCCEEDED");
        verify(outbox).enqueue(booking, "BOOKING_CONFIRMED");
    }

    @Test
    void deletePendingBookingReleasesPromotionUsageOnce() {
        Promotion promotion = promotion("10", 1);
        booking.setPromotion(promotion);
        booking.setBookingStatus("PENDING");
        departure.setDepartureBookedSlots(2);
        when(promotionRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(promotion));

        bookingService.delete(30L, user());

        assertEquals(0, promotion.getPromotionUsedCount());
        verify(promotionRepository, times(1)).save(promotion);
        assertEquals(0, departure.getDepartureBookedSlots());
    }

    @Test
    void releasePromotionUsageCalledTwiceDecrementsOnlyOnce() {
        Promotion promotion = promotion("10", 1);
        booking.setPromotion(promotion);
        when(promotionRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(promotion));

        bookingService.releasePromotionUsage(booking);
        bookingService.releasePromotionUsage(booking);

        assertEquals(0, promotion.getPromotionUsedCount());
        verify(promotionRepository, times(1)).save(promotion);
    }

    @Test
    void releasePromotionUsageWithNullPromotionIsNoOp() {
        booking.setPromotion(null);

        bookingService.releasePromotionUsage(booking);

        verify(promotionRepository, never()).findByIdForUpdate(any());
        verify(promotionRepository, never()).save(any(Promotion.class));
    }

    @Test
    void deleteCancelledBookingDoesNotReleasePromotionUsageAgain() {
        Promotion promotion = promotion("10", 1);
        booking.setPromotion(promotion);
        booking.setBookingStatus("CANCELLED");

        bookingService.delete(30L, user());

        assertEquals(1, promotion.getPromotionUsedCount());
        verify(promotionRepository, never()).findByIdForUpdate(40L);
    }
}
