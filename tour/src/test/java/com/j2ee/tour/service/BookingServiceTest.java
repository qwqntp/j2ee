package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.AdminBookingFilter;
import com.j2ee.tour.dto.request.BookingTravelerRequest;
import com.j2ee.tour.dto.request.BookingUpdateRequest;
import com.j2ee.tour.dto.request.CreateBookingRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Payment;
import com.j2ee.tour.model.Promotion;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.model.TourImage;
import com.j2ee.tour.model.Traveler;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.BookingSpecifications;
import com.j2ee.tour.repository.InvoiceRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.PromotionRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TravelerRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BookingServiceTest {

    private BookingRepository bookingRepository;
    private TourDepartureRepository departureRepository;
    private AccountRepository accountRepository;
    private PromotionRepository promotionRepository;
    private PaymentRepository paymentRepository;
    private InvoiceRepository invoiceRepository;
    private InvoiceService invoiceService;
    private TravelerRepository travelerRepository;
    private EmailService emailService;
    private AfterCommitMailDispatcher mailDispatcher;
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
        emailService = mock(EmailService.class);
        mailDispatcher = new AfterCommitMailDispatcher();
        outbox = mock(com.j2ee.tour.messaging.BusinessEmailOutbox.class);
        clock = Clock.fixed(Instant.parse("2026-11-05T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        bookingService = newBookingService(true);

        account = new Account();
        account.setAccountId(10L);
        account.setUsername("user");
        account.setAccountEmail("user@example.com");
        account.setEmailVerified(1);

        departure = new TourDeparture();
        departure.setDepartureId(20L);
        departure.setDepartureStatus("OPEN");
        departure.setDepartureStartDate(LocalDateTime.now().plusDays(2));
        departure.setDepartureEndDate(LocalDateTime.now().plusDays(4));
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
        booking.setBookingCreatedAt(LocalDateTime.now());

        when(bookingRepository.findById(30L)).thenReturn(Optional.of(booking));
        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(departureRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(departure));
        when(accountRepository.findById(10L)).thenReturn(Optional.of(account));
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(BigDecimal.ZERO);
        when(travelerRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        when(promotionRepository.save(any(Promotion.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private BookingService newBookingService(boolean requireEmailVerification) {
        return newBookingService(requireEmailVerification, 20, 24);
    }

    private BookingService newBookingService(boolean requireEmailVerification,
                                             int maxGuests, int cutoffHours) {
        return new BookingService(bookingRepository, departureRepository, accountRepository,
                promotionRepository, paymentRepository, invoiceRepository, invoiceService,
                travelerRepository, outbox, clock, requireEmailVerification,
                maxGuests, cutoffHours);
    }

    private AuthPrincipal principal(long id, String role) {
        return new AuthPrincipal(id, "user" + id, role);
    }

    private AuthPrincipal unverifiedPrincipal() {
        return new AuthPrincipal(10L, "user", "ROLE_USER", 1, 0);
    }

    @Test
    void operationalAccountsCannotCreatePersonalBookings() {
        for (String role : List.of("ROLE_ADMIN", "ROLE_STAFF")) {
            ApiException error = assertThrows(ApiException.class, () ->
                    bookingService.create(new CreateBookingRequest(20L, 1, null),
                            principal(10L, role)));
            assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        }
        ApiException error = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 1, null, null, null, 10L),
                        principal(10L, "ROLE_ADMIN")));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        verifyNoInteractions(departureRepository);
    }

    @Test
    void adminCanCreateBookingForSelectedAccount() {
        Account selected = new Account();
        selected.setAccountId(11L);
        selected.setAccountEmail("customer@example.com");
        when(accountRepository.findById(11L)).thenReturn(Optional.of(selected));
        ArgumentCaptor<Booking> captor = ArgumentCaptor.forClass(Booking.class);

        bookingService.create(new CreateBookingRequest(20L, 1, null, null, null, 11L),
                principal(2L, "ROLE_ADMIN"));

        verify(bookingRepository).save(captor.capture());
        assertEquals(11L, captor.getValue().getAccount().getAccountId());
    }

    @Test
    void customerCannotCreateBookingForAnotherAccount() {
        ApiException error = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 1, null, null, null, 11L),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        verify(accountRepository, never()).findById(11L);
    }

    @Test
    void staffCanReadAnotherCustomersBooking() {
        assertEquals(30L, bookingService.get(30L, principal(99, "ROLE_STAFF")).id());
    }

    @Test
    void staffCanConfirmAndCompleteAnotherCustomersBooking() {
        booking.setBookingStatus("PAID");
        departure.setDepartureEndDate(LocalDateTime.of(2026, 11, 4, 0, 0));
        assertEquals("CONFIRMED", bookingService.confirm(30L, principal(99, "ROLE_STAFF")).status());
        assertEquals("COMPLETED", bookingService.complete(30L, principal(99, "ROLE_STAFF")).status());
    }

    @Test
    void staffCanCancelAnotherCustomersPendingBooking() {
        assertEquals("CANCELLED", bookingService.cancel(30L, principal(99, "ROLE_STAFF")).status());
    }

    @Test
    void staffCannotCancelPaidBookingsEvenIfTheyOwnThem() {
        booking.setBookingStatus("PAID");
        ApiException error = assertThrows(ApiException.class,
                () -> bookingService.cancel(30L, principal(10, "ROLE_STAFF")));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertTrue(error.getMessage().contains("Refund support was removed"));
        assertEquals("PAID", booking.getBookingStatus());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void expiryCancelsOldUnpaidBookingReleasesResourcesAndQueuesMail() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusMinutes(30);
        booking.setBookingCreatedAt(cutoff.minusMinutes(1));
        departure.setDepartureBookedSlots(2);
        Promotion promo = promotion("PROMO", "10", 10, 1, null);
        booking.setPromotion(promo);
        when(promotionRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(promo));
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertTrue(bookingService.expirePending(30L, cutoff));
            assertEquals("CANCELLED", booking.getBookingStatus());
            assertEquals(0, departure.getDepartureBookedSlots());
            assertEquals(0, promo.getPromotionUsedCount());
            verify(outbox).enqueue(booking, "BOOKING_EXPIRED");
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            assertFalse(bookingService.expirePending(30L, cutoff));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void expiryLeavesFreshBookingUntouched() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusMinutes(30);
        booking.setBookingCreatedAt(cutoff.plusMinutes(1));
        assertFalse(bookingService.expirePending(30L, cutoff));
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void expiryLeavesAnySuccessfulPaymentUntouched() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusMinutes(30);
        booking.setBookingCreatedAt(cutoff.minusMinutes(1));
        when(paymentRepository.existsByBookingBookingIdAndPaymentStatus(30L, "SUCCESS")).thenReturn(true);
        assertFalse(bookingService.expirePending(30L, cutoff));
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void expiryLeavesUnresolvedVnpayEvenWhenAttemptIsOld() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusMinutes(30);
        booking.setBookingCreatedAt(cutoff.minusDays(1));
        Payment attempt = new Payment();
        attempt.setPaymentStatus("PENDING");
        attempt.setPaymentProviderTxnId("VNP0123456789ABCDEF0123456789ABCDEF");
        attempt.setPaymentCreatedAt(cutoff.minusDays(1));
        when(paymentRepository.findByBookingBookingIdAndPaymentMethodAndPaymentProviderTxnIdStartingWith(
                30L, "VNPAY", "VNP")).thenReturn(List.of(attempt));
        assertFalse(bookingService.expirePending(30L, cutoff));
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void staffDoesNotGainGenericUpdateOrDeleteOwnershipBypass() {
        assertThrows(ApiException.class, () -> bookingService.update(30L,
                new BookingUpdateRequest(null, null, "edited", null), principal(99, "ROLE_STAFF")));
        assertThrows(ApiException.class, () -> bookingService.delete(30L, principal(99, "ROLE_STAFF")));
    }

    private Promotion promotion(String code, String percentage, Integer usageLimit, int usedCount,
                                String minOrderAmount) {
        Promotion promotion = new Promotion();
        promotion.setPromotionId(40L);
        promotion.setPromotionName("Promo");
        promotion.setPromotionCode(code);
        promotion.setPromotionActive(true);
        promotion.setDiscountPercentage(new BigDecimal(percentage));
        promotion.setStartDate(LocalDate.of(2026, 11, 1));
        promotion.setEndDate(LocalDate.of(2026, 11, 30));
        promotion.setPromotionUsageLimit(usageLimit);
        promotion.setPromotionUsedCount(usedCount);
        promotion.setPromotionMinOrderAmount(minOrderAmount == null ? null : new BigDecimal(minOrderAmount));
        return promotion;
    }

    @Test
    void normalUserCannotChangeBookingStatus() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.update(30L,
                        new BookingUpdateRequest(null, null, null, "CANCELLED"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
        assertEquals("PENDING", booking.getBookingStatus());
    }

    @Test
    void normalUserCannotChangeStatusEvenWhenTransitionIsLegal() {
        booking.setBookingStatus("PAID");

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.update(30L,
                        new BookingUpdateRequest(null, null, null, "CONFIRMED"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
        assertEquals("PAID", booking.getBookingStatus());
    }

    @Test
    void normalUserCannotChangeBookingOwner() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.update(30L,
                        new BookingUpdateRequest(99L, null, null, null),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
        assertEquals(account.getAccountId(), booking.getAccount().getAccountId());
    }

    @Test
    void otherUserCannotUpdateBooking() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.update(30L,
                        new BookingUpdateRequest(null, 3, null, null),
                        principal(11L, "ROLE_USER")));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
        assertEquals(2, booking.getBookingGuestCount());
    }

    @Test
    void createRejectsAnUnverifiedAccountWhenVerificationIsRequired() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 1, "note"), unverifiedPrincipal()));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
        assertEquals("Email not verified", exception.getMessage());
        verify(bookingRepository, never()).save(any());
        verify(departureRepository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void createAllowsAnUnverifiedAccountWhenVerificationIsDisabled() {
        BookingService lenient = newBookingService(false);

        var response = lenient.create(new CreateBookingRequest(20L, 1, "note"),
                unverifiedPrincipal());

        assertNotNull(response);
        verify(bookingRepository).save(any(Booking.class));
    }

    @Test
    void createRejectsDepartureThatAlreadyStarted() {
        departure.setDepartureStartDate(LocalDateTime.now(clock).minusDays(1));
        departure.setDepartureEndDate(LocalDateTime.now(clock).plusDays(1));

        assertThrows(IllegalStateException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 1, "note"),
                        principal(10L, "ROLE_USER")));
    }

    @Test
    void createAcceptsDepartureBeyondTheBookingCutoff() {
        departure.setDepartureStartDate(LocalDateTime.now(clock).plusHours(25));
        departure.setDepartureEndDate(LocalDateTime.now(clock).plusHours(27));

        var response = bookingService.create(new CreateBookingRequest(20L, 1, "note"),
                principal(10L, "ROLE_USER"));

        assertNotNull(response);
        verify(bookingRepository).save(any(Booking.class));
    }

    @Test
    void createRejectsDepartureWithinTheBookingCutoff() {
        departure.setDepartureStartDate(LocalDateTime.now(clock).plusHours(23));
        departure.setDepartureEndDate(LocalDateTime.now(clock).plusHours(25));

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 1, "note"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void createRejectsGuestCountAboveTheConfiguredMaximum() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 21, "note"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void createAllowsGuestCountAboveDefaultWhenConfiguredMaximumIsRaised() {
        departure.setDepartureCapacity(30);
        BookingService raised = newBookingService(true, 30, 24);

        var response = raised.create(new CreateBookingRequest(20L, 21, "note"),
                principal(10L, "ROLE_USER"));

        assertNotNull(response);
        verify(bookingRepository).save(any(Booking.class));
    }

    @Test
    void paidBookingCannotBeCancelledAfterRefundSupportRemoved() {
        booking.setBookingStatus("PAID");

        ApiException exception = assertThrows(ApiException.class,
                () -> bookingService.cancel(30L, principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("Refund support was removed"));
        assertEquals("PAID", booking.getBookingStatus());
        verify(invoiceService, never()).voidForBooking(30L);
    }

    @Test
    void adminCanStillChangeBookingStatus() {
        var response = bookingService.update(30L,
                new BookingUpdateRequest(null, null, null, "CANCELLED"),
                principal(99L, "ROLE_ADMIN"));

        assertEquals("CANCELLED", response.status());
    }

    @Test
    void adminCannotSkipStateMachineOnGenericUpdate() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.update(30L,
                        new BookingUpdateRequest(null, null, null, "COMPLETED"),
                        principal(99L, "ROLE_ADMIN")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("PENDING", booking.getBookingStatus());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void adminCannotCancelPaidBookingViaGenericUpdateAfterRefundRemoval() {
        booking.setBookingStatus("PAID");

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.update(30L,
                        new BookingUpdateRequest(null, null, null, "CANCELLED"),
                        principal(99L, "ROLE_ADMIN")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("Refund support was removed"));
        assertEquals("PAID", booking.getBookingStatus());
        verify(bookingRepository, never()).save(any());
        verify(departureRepository, never()).findByIdForUpdate(20L);
        assertEquals(0, departure.getDepartureBookedSlots());
    }

    @Test
    void updateRejectsCancellingPartiallyPaidPendingBookingViaGenericUpdate() {
        booking.setBookingStatus("PENDING");
        departure.setDepartureBookedSlots(2);
        Promotion promotion = promotion("SUMMER", "10", 5, 1, null);
        booking.setPromotion(promotion);

        when(paymentRepository.sumSuccessfulPayments(30L))
                .thenReturn(new BigDecimal("100.00"));

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.update(30L,
                        new BookingUpdateRequest(null, null, null, "CANCELLED"),
                        principal(99L, "ROLE_ADMIN")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Partially paid bookings cannot be cancelled because refund support was removed",
                exception.getMessage());
        assertEquals("PENDING", booking.getBookingStatus());
        verify(bookingRepository, never()).save(any());
        assertEquals(2, departure.getDepartureBookedSlots());
        assertEquals(1, promotion.getPromotionUsedCount());
    }

    @Test
    void adminSettingStatusPaidCreatesInvoice() {
        when(paymentRepository.sumSuccessfulPayments(30L))
                .thenReturn(new BigDecimal("1000.00"));

        var response = bookingService.update(30L,
                new BookingUpdateRequest(null, null, null, "PAID"),
                principal(99L, "ROLE_ADMIN"));

        assertEquals("PAID", response.status());
        verify(invoiceService).createForPaidBooking(booking);
        verify(outbox).enqueue(booking, "PAYMENT_SUCCEEDED");
    }

    @Test
    void confirmingPaidBookingEnqueuesConfirmation() {
        booking.setBookingStatus("PAID");
        bookingService.confirm(30L, principal(10L, "ROLE_USER"));
        verify(outbox).enqueue(booking, "BOOKING_CONFIRMED");
    }

    @Test
    void cancellationSendsEmail() {
        booking.setBookingStatus("PENDING");

        bookingService.cancel(30L, principal(10L, "ROLE_USER"));

        verify(outbox).enqueue(booking, "BOOKING_CANCELLED");
    }

    @Test
    void cancellationDefersTheEmailUntilCommit() {
        booking.setBookingStatus("PENDING");

        TransactionSynchronizationManager.initSynchronization();
        try {
            bookingService.cancel(30L, principal(10L, "ROLE_USER"));

            verify(outbox).enqueue(booking, "BOOKING_CANCELLED");
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(emailService, never()).sendBookingCancellation(any(), any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void rolledBackCancellationSendsNoEmail() {
        booking.setBookingStatus("PENDING");

        TransactionSynchronizationManager.initSynchronization();
        try {
            bookingService.cancel(30L, principal(10L, "ROLE_USER"));
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(
                            TransactionSynchronization.STATUS_ROLLED_BACK));

            verify(emailService, never()).sendBookingCancellation(any(), any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void updateRejectsGuestCountChange() {
        departure.setDepartureBookedSlots(2);

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.update(30L,
                        new BookingUpdateRequest(null, 3, null, null),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Guest count cannot be changed; cancel and rebook instead", exception.getMessage());
        assertEquals(2, booking.getBookingGuestCount());
        assertEquals(new BigDecimal("1000.00"), booking.getBookingTotalAmount());
        assertEquals(2, departure.getDepartureBookedSlots());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void createWithTravelersSavesThemLinkedToBooking() {
        var response = bookingService.create(new CreateBookingRequest(
                        20L, 2, "note",
                        List.of(
                                new BookingTravelerRequest("Alice", "0901234567",
                                        "alice@example.com", LocalDate.of(1990, 1, 1), "FEMALE", "ID1"),
                                new BookingTravelerRequest("Bob", null, null, null, null, null)),
                        null),
                principal(10L, "ROLE_USER"));

        assertEquals(2, response.travelers().size());
        assertEquals("Alice", response.travelers().get(0).name());
        assertEquals("alice@example.com", response.travelers().get(0).email());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Traveler>> captor = ArgumentCaptor.forClass(List.class);
        verify(travelerRepository).saveAll(captor.capture());
        ArgumentCaptor<Booking> bookingCaptor = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(bookingCaptor.capture());
        assertSame(bookingCaptor.getValue(), captor.getValue().get(0).getBooking());
        assertEquals("0901234567", captor.getValue().get(0).getTravelerPhone());
    }

    @Test
    void createSendsConfirmationEmail() {
        var response = bookingService.create(
                new CreateBookingRequest(20L, 1, "note"),
                principal(10L, "ROLE_USER"));

        verify(outbox).enqueue(any(Booking.class), org.mockito.ArgumentMatchers.eq("BOOKING_CREATED"));
    }

    @Test
    void createDefersTheConfirmationEmailUntilCommit() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            var response = bookingService.create(
                    new CreateBookingRequest(20L, 1, "note"),
                    principal(10L, "ROLE_USER"));

            verify(outbox).enqueue(any(Booking.class), org.mockito.ArgumentMatchers.eq("BOOKING_CREATED"));
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(emailService, never()).sendBookingConfirmation(any(), any(), any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void createRejectsTravelerCountMismatch() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(
                                20L, 2, "note",
                                List.of(new BookingTravelerRequest("Alice", null, null, null, null, null)),
                                null),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Traveler list size must match guestCount", exception.getMessage());
    }

    @Test
    void createAppliesPromotionAndIncrementsUsage() {
        Promotion promotion = promotion("SUMMER", "10", 5, 1, "500.00");
        when(promotionRepository.findByPromotionCodeIgnoreCaseForUpdate("SUMMER"))
                .thenReturn(Optional.of(promotion));

        var response = bookingService.create(
                new CreateBookingRequest(20L, 2, "note", null, "SUMMER"),
                principal(10L, "ROLE_USER"));

        assertEquals(new BigDecimal("1000.00"), response.subtotal());
        assertEquals(new BigDecimal("100.00"), response.discountAmount());
        assertEquals(new BigDecimal("900.00"), response.totalAmount());
        assertEquals("SUMMER", response.promotion().code());
        assertEquals(2, promotion.getPromotionUsedCount());
    }

    @Test
    void createRejectsInactivePromotion() {
        Promotion promotion = promotion("SUMMER", "10", 5, 0, null);
        promotion.setPromotionActive(false);
        when(promotionRepository.findByPromotionCodeIgnoreCaseForUpdate("SUMMER"))
                .thenReturn(Optional.of(promotion));

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 2, "note", null, "SUMMER"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Promotion is not active", exception.getMessage());
    }

    @Test
    void createRejectsExpiredPromotion() {
        Promotion promotion = promotion("SUMMER", "10", 5, 0, null);
        promotion.setEndDate(LocalDate.of(2026, 10, 31));
        when(promotionRepository.findByPromotionCodeIgnoreCaseForUpdate("SUMMER"))
                .thenReturn(Optional.of(promotion));

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 2, "note", null, "SUMMER"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Promotion is not valid today", exception.getMessage());
    }

    @Test
    void createRejectsPromotionOverUsageLimit() {
        Promotion promotion = promotion("SUMMER", "10", 1, 1, null);
        when(promotionRepository.findByPromotionCodeIgnoreCaseForUpdate("SUMMER"))
                .thenReturn(Optional.of(promotion));

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 2, "note", null, "SUMMER"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Promotion usage limit reached", exception.getMessage());
    }

    @Test
    void createRejectsPromotionBelowMinimumOrder() {
        Promotion promotion = promotion("SUMMER", "10", 5, 0, "2000.00");
        when(promotionRepository.findByPromotionCodeIgnoreCaseForUpdate("SUMMER"))
                .thenReturn(Optional.of(promotion));

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 2, "note", null, "SUMMER"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Order does not meet promotion minimum amount", exception.getMessage());
    }

    @Test
    void createRejectsUnknownPromotionCode() {
        when(promotionRepository.findByPromotionCodeIgnoreCaseForUpdate("NOPE"))
                .thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.create(new CreateBookingRequest(20L, 2, "note", null, "NOPE"),
                        principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Promotion code is invalid", exception.getMessage());
    }

    @Test
    void cancelReleasesSeatsAndPromotionUsage() {
        Promotion promotion = promotion("SUMMER", "10", 5, 3, null);
        booking.setPromotion(promotion);
        departure.setDepartureBookedSlots(2);
        when(promotionRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(promotion));

        var response = bookingService.cancel(30L, principal(10L, "ROLE_USER"));

        assertEquals("CANCELLED", response.status());
        assertEquals(0, departure.getDepartureBookedSlots());
        assertEquals(2, promotion.getPromotionUsedCount());
    }

    @Test
    void otherUserCannotCancelBooking() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.cancel(30L, principal(11L, "ROLE_USER")));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
        assertEquals("PENDING", booking.getBookingStatus());
        assertEquals(0, departure.getDepartureBookedSlots());
    }

    @Test
    void cancelRejectsPaidBooking() {
        booking.setBookingStatus("PAID");

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.cancel(30L, principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("Refund support was removed"));
        assertEquals("PAID", booking.getBookingStatus());
    }

    @Test
    void cancelRejectsConfirmedBookingAfterRefundSupportRemoved() {
        booking.setBookingStatus("CONFIRMED");

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.cancel(30L, principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertTrue(exception.getMessage().contains("Refund support was removed"));
        assertEquals("CONFIRMED", booking.getBookingStatus());
    }

    @Test
    void cancelRejectsAlreadyCancelledBooking() {
        booking.setBookingStatus("CANCELLED");

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.cancel(30L, principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Only pending unpaid bookings can be cancelled", exception.getMessage());
    }

    @Test
    void confirmMovesPaidBookingToConfirmed() {
        booking.setBookingStatus("PAID");

        var response = bookingService.confirm(30L, principal(10L, "ROLE_USER"));

        assertEquals("CONFIRMED", response.status());
        assertEquals("CONFIRMED", booking.getBookingStatus());
    }

    @Test
    void confirmRejectsPendingBooking() {
        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.confirm(30L, principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Only paid bookings can be confirmed", exception.getMessage());
        assertEquals("PENDING", booking.getBookingStatus());
    }

    @Test
    void completeMovesConfirmedBookingToCompleted() {
        booking.setBookingStatus("CONFIRMED");
        departure.setDepartureEndDate(LocalDateTime.of(2026, 11, 4, 0, 0));

        var response = bookingService.complete(30L, principal(10L, "ROLE_USER"));

        assertEquals("COMPLETED", response.status());
        assertEquals("COMPLETED", booking.getBookingStatus());
    }

    @Test
    void completeRejectsPaidBooking() {
        booking.setBookingStatus("PAID");

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.complete(30L, principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Only confirmed bookings can be completed", exception.getMessage());
        assertEquals("PAID", booking.getBookingStatus());
    }

    @Test
    void completeRejectsTripBeforeDepartureEnds() {
        booking.setBookingStatus("CONFIRMED");
        departure.setDepartureEndDate(LocalDateTime.of(2026, 11, 6, 0, 0));

        ApiException exception = assertThrows(ApiException.class, () ->
                bookingService.complete(30L, principal(10L, "ROLE_USER")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Trip has not finished yet", exception.getMessage());
        assertEquals("CONFIRMED", booking.getBookingStatus());
    }

    @Test
    void completeAllowsTripAfterDepartureEnds() {
        booking.setBookingStatus("CONFIRMED");
        departure.setDepartureEndDate(LocalDateTime.of(2026, 11, 4, 0, 0));

        assertEquals("COMPLETED", bookingService.complete(30L, principal(10L, "ROLE_USER")).status());
    }

    @Test
    void listScopesToCurrentUserAndDefaultsToNewestFirst() {
        when(bookingRepository.findByAccountAccountId(eq(10L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(booking)));

        var response = bookingService.list(PageRequest.of(0, 10), principal(10L, "ROLE_USER"));

        assertEquals(1, response.content().size());
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(bookingRepository).findByAccountAccountId(eq(10L), captor.capture());
        Sort.Order order = captor.getValue().getSort().getOrderFor("bookingCreatedAt");
        assertNotNull(order);
        assertEquals(Sort.Direction.DESC, order.getDirection());
    }

    @Test
    void detailIncludesAppliedPromotionInfo() {
        Promotion promotion = promotion("SUMMER", "10", 5, 1, null);
        booking.setPromotion(promotion);

        var response = bookingService.get(30L, principal(10L, "ROLE_USER"));

        assertEquals("SUMMER", response.promotion().code());
        assertEquals("Promo", response.promotion().name());
    }

    @Test
    void bookingResponseIncludesTourAndDepartureSummary() {
        Tour tour = new Tour();
        tour.setTourId(50L);
        tour.setTourName("Hoi An Slow Days");
        TourImage image = new TourImage();
        image.setImageUrl("https://example.com/hoi-an.jpg");
        tour.setTourImages(List.of(image));
        departure.setTour(tour);
        departure.setDepartureStartDate(LocalDateTime.of(2026, 12, 1, 9, 0));
        departure.setDepartureEndDate(LocalDateTime.of(2026, 12, 3, 18, 0));
        departure.setDepartureMeetingPoint("Hoi An old town");

        var response = bookingService.get(30L, principal(10L, "ROLE_USER"));

        assertNotNull(response.tour());
        assertEquals(50L, response.tour().tourId());
        assertEquals("Hoi An Slow Days", response.tour().tourName());
        assertEquals("https://example.com/hoi-an.jpg", response.tour().imageUrl());
        assertEquals(LocalDateTime.of(2026, 12, 1, 9, 0), response.tour().startDate());
        assertEquals(LocalDateTime.of(2026, 12, 3, 18, 0), response.tour().endDate());
        assertEquals("Hoi An old town", response.tour().meetingPoint());
        assertEquals("OPEN", response.tour().departureStatus());
    }

    @Test
    void bookingResponseLeavesTourSummaryEmptyWithoutTour() {
        var response = bookingService.get(30L, principal(10L, "ROLE_USER"));

        assertNull(response.tour());
    }

    @Test
    void invalidBookingStatusReturnsBadRequest() {
        ApiException exception = assertThrows(ApiException.class,
                () -> bookingService.list(PageRequest.of(0, 20), principal(99L, "ROLE_ADMIN"),
                        new AdminBookingFilter("BOGUS", null, null, null)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Invalid booking status", exception.getMessage());
    }

    @Test
    void reversedDateRangeReturnsBadRequest() {
        ApiException exception = assertThrows(ApiException.class,
                () -> bookingService.list(PageRequest.of(0, 20), principal(99L, "ROLE_ADMIN"),
                        new AdminBookingFilter(null, LocalDate.of(2026, 11, 20),
                                LocalDate.of(2026, 11, 1), null)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("from must be on or before to", exception.getMessage());
    }

    @Test
    void adminSearchPatternEscapesLikeWildcards() {
        assertEquals("%50\\%\\_off%", BookingSpecifications.likePattern("50%_off"));
        assertEquals("%a\\\\b%", BookingSpecifications.likePattern("a\\b"));
    }

    @Test
    void adminListWithFilterUsesSpecification() {
        stubSpecificationPage();

        var response = bookingService.list(PageRequest.of(0, 20), principal(99L, "ROLE_ADMIN"),
                new AdminBookingFilter("PENDING", null, null, "hoi an"));

        assertEquals(1, response.content().size());
        verify(bookingRepository).findAll(anySpecification(), any(Pageable.class));
        verify(bookingRepository, never()).findByAccountAccountId(anyLong(), any(Pageable.class));
    }

    @Test
    void nonAdminListWithFilterStaysAccountScoped() {
        stubSpecificationPage();

        bookingService.list(PageRequest.of(0, 20), principal(10L, "ROLE_USER"),
                new AdminBookingFilter(null, null, null, null));

        verify(bookingRepository, never()).findByAccountAccountId(anyLong(), any(Pageable.class));
        ArgumentCaptor<Specification<Booking>> captor = specificationCaptor();
        verify(bookingRepository).findAll(captor.capture(), any(Pageable.class));
        assertOwnerScope(captor.getValue(), 10L);
    }

    @Test
    void ownedBySpecificationScopesToAccount() {
        assertOwnerScope(BookingSpecifications.ownedBy(10L), 10L);
    }

    @SuppressWarnings("unchecked")
    private Specification<Booking> anySpecification() {
        return any(Specification.class);
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<Specification<Booking>> specificationCaptor() {
        return ArgumentCaptor.forClass((Class) Specification.class);
    }

    private void stubSpecificationPage() {
        when(bookingRepository.findAll(anySpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(booking)));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void assertOwnerScope(Specification<Booking> spec, Long accountId) {
        Root<Booking> root = mock(Root.class);
        CriteriaQuery<Booking> query = mock(CriteriaQuery.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        Path accountPath = mock(Path.class);
        Path accountIdPath = mock(Path.class);
        when(root.get("account")).thenReturn(accountPath);
        when(accountPath.get("accountId")).thenReturn(accountIdPath);

        spec.toPredicate(root, query, cb);

        verify(cb).equal(accountIdPath, accountId);
    }
}
