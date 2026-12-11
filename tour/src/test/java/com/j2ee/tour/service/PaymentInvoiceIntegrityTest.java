package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.PaymentUpdateRequest;
import com.j2ee.tour.messaging.BusinessEmailOutbox;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Payment;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentInvoiceIntegrityTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 5, 10, 30);

    private BookingRepository bookingRepository;
    private PaymentRepository paymentRepository;
    private InvoiceService invoiceService;
    private PaymentService paymentService;
    private Booking booking;

    @BeforeEach
    void setUp() {
        bookingRepository = mock(BookingRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        invoiceService = mock(InvoiceService.class);
        Clock clock = Clock.fixed(Instant.parse("2026-11-05T03:00:00Z"), ZoneOffset.UTC);
        paymentService = new PaymentService(bookingRepository, paymentRepository,
                new PaymentSignatureService("unit-test-callback-secret"), invoiceService, clock,
                mock(BusinessEmailOutbox.class));

        booking = new Booking();
        booking.setBookingId(30L);
        booking.setBookingCode("BK-20261105-0001");
        booking.setBookingTotalAmount(new BigDecimal("1000.00"));
        booking.setBookingStatus("PAID");

        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(bookingRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findBookingIdByPaymentId(50L)).thenReturn(Optional.of(30L));
        when(paymentRepository
                .findByBookingBookingIdAndPaymentMethodAndPaymentProviderTxnIdStartingWith(
                        30L, "VNPAY", "VNP"))
                .thenReturn(List.of());
    }

    private Payment payment(String status) {
        Payment payment = new Payment();
        payment.setPaymentId(50L);
        payment.setBooking(booking);
        payment.setPaymentAmount(new BigDecimal("1000.00"));
        payment.setPaymentMethod("CASH");
        payment.setPaymentProviderTxnId("txn-cash-50");
        payment.setPaymentStatus(status);
        payment.setPaymentPaidAt("SUCCESS".equals(status) ? NOW : null);
        payment.setPaymentCreatedAt(NOW);
        when(paymentRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(payment));
        return payment;
    }

    @Test
    void deleteSuccessPaymentRejectedForConfirmedBooking() {
        booking.setBookingStatus("CONFIRMED");
        payment("SUCCESS");

        ApiException error = assertThrows(ApiException.class, () -> paymentService.delete(50L));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("CONFIRMED", booking.getBookingStatus());
        verify(paymentRepository, never()).delete(any(Payment.class));
        verify(invoiceService, never()).markUnpaidForBooking(anyLong());
    }

    @Test
    void deleteSuccessPaymentRejectedForCompletedBooking() {
        booking.setBookingStatus("COMPLETED");
        payment("SUCCESS");

        ApiException error = assertThrows(ApiException.class, () -> paymentService.delete(50L));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("COMPLETED", booking.getBookingStatus());
        verify(paymentRepository, never()).delete(any(Payment.class));
        verify(invoiceService, never()).markUnpaidForBooking(anyLong());
    }

    @Test
    void deleteFailedPaymentStillAllowedForConfirmedBooking() {
        booking.setBookingStatus("CONFIRMED");
        Payment payment = payment("FAILED");

        assertDoesNotThrow(() -> paymentService.delete(50L));

        verify(paymentRepository).delete(payment);
        assertEquals("CONFIRMED", booking.getBookingStatus());
        verify(invoiceService, never()).markUnpaidForBooking(anyLong());
    }

    @Test
    void deleteOnlySuccessPaymentOnPaidBookingDowngradesBookingAndInvoice() {
        Payment payment = payment("SUCCESS");
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(BigDecimal.ZERO);

        paymentService.delete(50L);

        verify(paymentRepository).delete(payment);
        assertEquals("PENDING", booking.getBookingStatus());
        verify(invoiceService).markUnpaidForBooking(30L);
    }

    @Test
    void deleteSuccessPaymentOnPaidBookingKeepsPaidWhenOtherPaymentsCoverTotal() {
        payment("SUCCESS");
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(new BigDecimal("1000.00"));

        paymentService.delete(50L);

        assertEquals("PAID", booking.getBookingStatus());
        verify(invoiceService, never()).markUnpaidForBooking(anyLong());
    }

    @Test
    void deletePendingPaymentOnPendingBookingEnsuresInvoiceIsNotPaid() {
        booking.setBookingStatus("PENDING");
        payment("PENDING");
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(BigDecimal.ZERO);

        paymentService.delete(50L);

        assertEquals("PENDING", booking.getBookingStatus());
        verify(invoiceService).markUnpaidForBooking(30L);
    }

    @Test
    void updateSuccessToFailedRejectedForConfirmedBooking() {
        booking.setBookingStatus("CONFIRMED");
        Payment payment = payment("SUCCESS");

        ApiException error = assertThrows(ApiException.class,
                () -> paymentService.update(50L, new PaymentUpdateRequest(null, null, "FAILED")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("SUCCESS", payment.getPaymentStatus());
        assertEquals("CONFIRMED", booking.getBookingStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
        verify(invoiceService, never()).markUnpaidForBooking(anyLong());
    }

    @Test
    void updateSuccessToPendingRejectedForCompletedBooking() {
        booking.setBookingStatus("COMPLETED");
        Payment payment = payment("SUCCESS");

        ApiException error = assertThrows(ApiException.class,
                () -> paymentService.update(50L, new PaymentUpdateRequest(null, null, "PENDING")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("SUCCESS", payment.getPaymentStatus());
        assertEquals("COMPLETED", booking.getBookingStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
        verify(invoiceService, never()).markUnpaidForBooking(anyLong());
    }

    @Test
    void updateSuccessToFailedOnPaidBookingDowngradesBookingAndInvoice() {
        Payment payment = payment("SUCCESS");
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(BigDecimal.ZERO);

        var response = paymentService.update(50L, new PaymentUpdateRequest(null, null, "FAILED"));

        assertEquals("FAILED", response.status());
        assertNull(response.paidAt());
        assertEquals("FAILED", payment.getPaymentStatus());
        assertEquals("PENDING", booking.getBookingStatus());
        verify(invoiceService).markUnpaidForBooking(30L);
    }

    @Test
    void updateSuccessToPendingOnPendingBookingMarksInvoiceUnpaid() {
        booking.setBookingStatus("PENDING");
        payment("SUCCESS");
        when(paymentRepository.sumSuccessfulPayments(30L)).thenReturn(BigDecimal.ZERO);

        var response = paymentService.update(50L, new PaymentUpdateRequest(null, null, "PENDING"));

        assertEquals("PENDING", response.status());
        assertEquals("PENDING", booking.getBookingStatus());
        verify(invoiceService).markUnpaidForBooking(30L);
    }

    @Test
    void updateMethodOnlyOnSuccessPaymentForConfirmedBookingStillAllowed() {
        booking.setBookingStatus("CONFIRMED");
        Payment payment = payment("SUCCESS");

        var response = paymentService.update(50L, new PaymentUpdateRequest("CARD", null, "SUCCESS"));

        assertEquals("SUCCESS", response.status());
        assertEquals("CARD", response.paymentMethod());
        assertEquals("CARD", payment.getPaymentMethod());
        assertEquals("CONFIRMED", booking.getBookingStatus());
        verify(invoiceService, never()).markUnpaidForBooking(anyLong());
    }
}