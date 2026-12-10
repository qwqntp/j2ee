package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.PaymentCallbackRequest;
import com.j2ee.tour.dto.request.PaymentCreateRequest;
import com.j2ee.tour.dto.request.PaymentUpdateRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Payment;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private static final String SECRET = "unit-test-callback-secret";
    private static final LocalDateTime NOW =
            LocalDateTime.of(2026, 11, 5, 10, 30);

    private BookingRepository bookingRepository;
    private PaymentRepository paymentRepository;
    private InvoiceService invoiceService;
    private PaymentService paymentService;
    private com.j2ee.tour.messaging.BusinessEmailOutbox outbox;

    private Booking booking;
    private Account account;

    @Test
    void paymentTransitionEnqueuesOnceAndRepeatedRecomputationDoesNotEnqueueAgain() {
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(new BigDecimal("1000.00"));
        paymentService.recomputeBookingStatus(booking, null);
        paymentService.recomputeBookingStatus(booking, null);
        verify(outbox).enqueue(booking, "PAYMENT_SUCCEEDED");
    }

    @BeforeEach
    void setUp() {
        bookingRepository = mock(BookingRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        invoiceService = mock(InvoiceService.class);
        outbox = mock(com.j2ee.tour.messaging.BusinessEmailOutbox.class);
        Clock clock = Clock.fixed(Instant.parse("2026-11-05T03:30:00Z"),
                ZoneId.of("Asia/Ho_Chi_Minh"));
        paymentService = new PaymentService(bookingRepository, paymentRepository,
                new PaymentSignatureService(SECRET), invoiceService, clock, outbox);

        account = new Account();
        account.setAccountId(10L);
        account.setUsername("user");

        booking = new Booking();
        booking.setBookingId(30L);
        booking.setBookingCode("BK-20261105-0001");
        booking.setAccount(account);
        booking.setBookingGuestCount(2);
        booking.setBookingUnitPrice(new BigDecimal("500.00"));
        booking.setBookingSubtotal(new BigDecimal("1000.00"));
        booking.setBookingDiscountAmount(BigDecimal.ZERO);
        booking.setBookingTotalAmount(new BigDecimal("1000.00"));
        booking.setBookingStatus("PENDING");
        booking.setBookingCreatedAt(NOW);

        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByPaymentProviderTxnId(any())).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(new BigDecimal("1000.00"));
        when(paymentRepository.sumSuccessfulPayments(anyLong(), any())).thenReturn(BigDecimal.ZERO);
    }

    private AuthPrincipal owner() {
        return new AuthPrincipal(10L, "user", "ROLE_USER");
    }

    private AuthPrincipal otherUser() {
        return new AuthPrincipal(11L, "other", "ROLE_USER");
    }

    private AuthPrincipal admin() {
        return new AuthPrincipal(99L, "admin", "ROLE_ADMIN");
    }

    private String sign(Long bookingId, String txnId, BigDecimal amount, String method,
                        boolean successful) {
        String payload = bookingId + "|" + txnId + "|" + method + "|" + successful + "|"
                + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private PaymentCallbackRequest callback(String txn, String amount, boolean successful) {
        BigDecimal value = new BigDecimal(amount);
        return new PaymentCallbackRequest(txn, value, "CARD", successful,
                sign(30L, txn, value, "CARD", successful));
    }

    @Test
    void callbackRejectsInvalidSignature() {
        PaymentCallbackRequest request = new PaymentCallbackRequest(
                "txn-bad", new BigDecimal("1000.00"), "CARD", true, "not-a-signature");

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.handleCallback(30L, request, owner()));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    @Test
    void callbackRejectsTamperedAmount() {
        PaymentCallbackRequest request = callback("txn-small", "1.00", true);

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.handleCallback(30L, request, owner()));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    @Test
    void callbackStoresBookingTotalAndServerPaidAt() {
        var response = paymentService.handleCallback(30L, callback("txn-ok", "1000.00", true), owner());

        assertEquals(new BigDecimal("1000.00"), response.amount());
        assertEquals("SUCCESS", response.status());
        assertEquals(NOW, response.paidAt());
        assertEquals("PAID", booking.getBookingStatus());
        verify(invoiceService).createForPaidBooking(booking);
    }

    @Test
    void otherUserCannotConfirmPaymentForBooking() {
        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.handleCallback(30L, callback("txn-other", "1000.00", true), otherUser()));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
    }

    @Test
    void callbackIsIdempotentForTheSameBooking() {
        Payment existing = new Payment();
        existing.setPaymentId(50L);
        existing.setBooking(booking);
        existing.setPaymentAmount(new BigDecimal("1000.00"));
        existing.setPaymentMethod("CARD");
        existing.setPaymentProviderTxnId("txn-ok");
        existing.setPaymentStatus("SUCCESS");
        existing.setPaymentPaidAt(NOW);
        existing.setPaymentCreatedAt(NOW);
        when(paymentRepository.findByPaymentProviderTxnId("txn-ok")).thenReturn(Optional.of(existing));

        var response = paymentService.handleCallback(30L, callback("txn-ok", "1000.00", true), owner());

        assertEquals(50L, response.id());
    }

    @Test
    void callbackRejectsProviderTransactionForAnotherBooking() {
        Booking otherBooking = new Booking();
        otherBooking.setBookingId(31L);
        Payment existing = new Payment();
        existing.setPaymentId(51L);
        existing.setBooking(otherBooking);
        existing.setPaymentProviderTxnId("txn-ok");
        when(paymentRepository.findByPaymentProviderTxnId("txn-ok")).thenReturn(Optional.of(existing));

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.handleCallback(30L, callback("txn-ok", "1000.00", true), admin()));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
    }

    @Test
    void callbackRejectsSecondSuccessfulPaymentOnFullyPaidBooking() {
        when(paymentRepository.sumSuccessfulPayments(30L, null))
                .thenReturn(new BigDecimal("1000.00"));

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.handleCallback(30L,
                        callback("txn-second", "1000.00", true), owner()));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void callbackRecordsOnlyOutstandingBalanceForSuccess() {
        when(paymentRepository.sumSuccessfulPayments(30L, null))
                .thenReturn(new BigDecimal("300.00"));
        when(paymentRepository.sumSuccessfulPayments(30L))
                .thenReturn(new BigDecimal("1000.00"));

        var response = paymentService.handleCallback(30L,
                callback("txn-partial", "1000.00", true), owner());

        assertEquals(new BigDecimal("700.00"), response.amount());
        assertEquals("PAID", booking.getBookingStatus());
    }

    @Test
    void mockPaymentMarksBookingPaidAndCreatesInvoice() {
        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));
        when(paymentRepository.sumSuccessfulPayments(30L))
                .thenReturn(BigDecimal.ZERO, new BigDecimal("1000.00"));

        var response = paymentService.payMock(30L, owner());

        assertEquals("SUCCESS", response.status());
        assertEquals(new BigDecimal("1000.00"), response.amount());
        assertEquals("PAID", booking.getBookingStatus());
        verify(invoiceService).createForPaidBooking(booking);
    }

    @Test
    void mockPaymentIsIdempotentForPaidBooking() {
        booking.setBookingStatus("PAID");
        Payment existing = new Payment();
        existing.setPaymentId(50L);
        existing.setBooking(booking);
        existing.setPaymentAmount(new BigDecimal("1000.00"));
        existing.setPaymentMethod("CARD");
        existing.setPaymentProviderTxnId("MOCK-existing");
        existing.setPaymentStatus("SUCCESS");
        existing.setPaymentPaidAt(NOW);
        existing.setPaymentCreatedAt(NOW);

        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));
        when(paymentRepository
                .findFirstByBookingBookingIdAndPaymentStatusOrderByPaymentIdDesc(30L, "SUCCESS"))
                .thenReturn(Optional.of(existing));

        var response = paymentService.payMock(30L, owner());

        assertEquals(50L, response.id());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void otherUserCannotUseMockPayment() {
        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.payMock(30L, otherUser()));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
    }

    @Test
    void mockPaymentRejectsCancelledBooking() {
        booking.setBookingStatus("CANCELLED");
        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.payMock(30L, owner()));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
    }

    @Test
    void createDerivesPendingPaymentFromBooking() {
        var response = paymentService.create(
                new PaymentCreateRequest(30L, "CASH", "txn-cash"));

        assertEquals(new BigDecimal("1000.00"), response.amount());
        assertEquals("PENDING", response.status());
        assertNull(response.paidAt());
    }

    @Test
    void createRecordsSuccessfulCashPaymentAndPaysBooking() {
        var response = paymentService.create(
                new PaymentCreateRequest(30L, "CASH", null, "SUCCESS"));

        assertEquals("SUCCESS", response.status());
        assertNotNull(response.paidAt());
        assertEquals("PAID", booking.getBookingStatus());
        verify(invoiceService).createForPaidBooking(booking);
    }

    @Test
    void createRejectsSuccessfulPaymentForCancelledBooking() {
        booking.setBookingStatus("CANCELLED");
        ApiException error = assertThrows(ApiException.class, () ->
                paymentService.create(new PaymentCreateRequest(30L, "CARD", null, "SUCCESS")));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void updateRejectsTransitionToSuccessForCancelledBooking() {
        booking.setBookingStatus("CANCELLED");
        Payment payment = pendingPayment();
        ApiException error = assertThrows(ApiException.class, () ->
                paymentService.update(50L, new PaymentUpdateRequest("CASH", null, "SUCCESS")));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("PENDING", payment.getPaymentStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void updateDerivesPaidAtFromServerForSuccessfulPayment() {
        Payment payment = new Payment();
        payment.setPaymentId(50L);
        payment.setBooking(booking);
        payment.setPaymentAmount(new BigDecimal("1000.00"));
        payment.setPaymentMethod("CASH");
        payment.setPaymentStatus("PENDING");
        payment.setPaymentCreatedAt(NOW);
        when(paymentRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(payment));
        when(paymentRepository.findBookingIdByPaymentId(50L)).thenReturn(Optional.of(30L));

        var response = paymentService.update(50L,
                new PaymentUpdateRequest("CASH", null, "SUCCESS"));

        assertEquals("SUCCESS", response.status());
        assertNotNull(response.paidAt());
    }

    @Test
    void createRejectsSuccessfulPaymentWhenBookingIsFullyPaid() {
        when(paymentRepository.sumSuccessfulPayments(30L, null))
                .thenReturn(new BigDecimal("1000.00"));

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.create(new PaymentCreateRequest(30L, "CASH", null, "SUCCESS")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void createRecordsOnlyOutstandingBalanceForSuccessfulPayment() {
        when(paymentRepository.sumSuccessfulPayments(30L, null))
                .thenReturn(new BigDecimal("600.00"));
        when(paymentRepository.sumSuccessfulPayments(30L))
                .thenReturn(new BigDecimal("1000.00"));

        var response = paymentService.create(
                new PaymentCreateRequest(30L, "CASH", null, "SUCCESS"));

        assertEquals(new BigDecimal("400.00"), response.amount());
        assertEquals("SUCCESS", response.status());
        assertEquals("PAID", booking.getBookingStatus());
    }

    @Test
    void updateClampsSuccessToOutstandingBalanceExcludingItself() {
        Payment payment = pendingPayment();

        var response = paymentService.update(50L,
                new PaymentUpdateRequest("CASH", null, "SUCCESS"));

        assertEquals(new BigDecimal("700.00"), response.amount());
        assertEquals("SUCCESS", response.status());

        InOrder order = inOrder(paymentRepository, bookingRepository);
        order.verify(paymentRepository).findBookingIdByPaymentId(50L);
        order.verify(bookingRepository).findByIdForUpdate(30L);
        order.verify(paymentRepository).findByIdForUpdate(50L);
        order.verify(paymentRepository).sumSuccessfulPayments(30L, 50L);
    }

    @Test
    void updateRejectsSuccessWhenNothingRemains() {
        pendingPayment();
        when(paymentRepository.sumSuccessfulPayments(30L, 50L))
                .thenReturn(new BigDecimal("1000.00"));

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.update(50L,
                        new PaymentUpdateRequest("CASH", null, "SUCCESS")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void concurrentSuccessfulCreatesCannotExceedBookingTotal() {
        // Serialized interleaving: the first create sees 600 paid and records the 400 balance;
        // the second create re-reads the capped total inside its own booking lock and is rejected.
        when(paymentRepository.sumSuccessfulPayments(30L, null))
                .thenReturn(new BigDecimal("600.00"), new BigDecimal("1000.00"));
        when(paymentRepository.sumSuccessfulPayments(30L))
                .thenReturn(new BigDecimal("1000.00"), new BigDecimal("1000.00"));

        var first = paymentService.create(new PaymentCreateRequest(30L, "CASH", null, "SUCCESS"));
        assertEquals(new BigDecimal("400.00"), first.amount());

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.create(new PaymentCreateRequest(30L, "CASH", null, "SUCCESS")));
        assertEquals(HttpStatus.CONFLICT, exception.getStatus());

        // Both creates read the paid total only after acquiring the pessimistic booking lock.
        InOrder order = inOrder(bookingRepository, paymentRepository);
        order.verify(bookingRepository).findByIdForUpdate(30L);
        order.verify(paymentRepository).sumSuccessfulPayments(30L, null);
        order.verify(bookingRepository).findByIdForUpdate(30L);
        order.verify(paymentRepository).sumSuccessfulPayments(30L, null);
    }

    @Test
    void publicCallbackAppliesWithoutAnyPrincipal() {
        var response = paymentService.handlePublicCallback(30L,
                callback("txn-public", "1000.00", true));

        assertEquals(new BigDecimal("1000.00"), response.amount());
        assertEquals("SUCCESS", response.status());
        assertEquals("PAID", booking.getBookingStatus());
        verify(invoiceService).createForPaidBooking(booking);
    }

    @Test
    void publicCallbackRejectsInvalidSignature() {
        PaymentCallbackRequest request = new PaymentCallbackRequest(
                "txn-public-bad", new BigDecimal("1000.00"), "CARD", true, "bad");

        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.handlePublicCallback(30L, request));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    @Test
    void publicCallbackRejectsAmountMismatch() {
        ApiException exception = assertThrows(ApiException.class,
                () -> paymentService.handlePublicCallback(30L, callback("txn-small", "1.00", true)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    @Test
    void publicCallbackIsIdempotentForDuplicateTransaction() {
        Payment existing = new Payment();
        existing.setPaymentId(50L);
        existing.setBooking(booking);
        existing.setPaymentAmount(new BigDecimal("1000.00"));
        existing.setPaymentMethod("CARD");
        existing.setPaymentProviderTxnId("txn-public-dup");
        existing.setPaymentStatus("SUCCESS");
        existing.setPaymentPaidAt(NOW);
        existing.setPaymentCreatedAt(NOW);
        when(paymentRepository.findByPaymentProviderTxnId("txn-public-dup"))
                .thenReturn(Optional.of(existing));

        var response = paymentService.handlePublicCallback(30L,
                callback("txn-public-dup", "1000.00", true));

        assertEquals(50L, response.id());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    private Payment pendingPayment() {
        Payment payment = new Payment();
        payment.setPaymentId(50L);
        payment.setBooking(booking);
        payment.setPaymentAmount(new BigDecimal("1000.00"));
        payment.setPaymentMethod("CASH");
        payment.setPaymentStatus("PENDING");
        payment.setPaymentCreatedAt(NOW);
        when(paymentRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(payment));
        when(paymentRepository.findBookingIdByPaymentId(50L)).thenReturn(Optional.of(30L));
        when(paymentRepository.sumSuccessfulPayments(30L, 50L))
                .thenReturn(new BigDecimal("300.00"));
        return payment;
    }
}
