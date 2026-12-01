package com.j2ee.tour.service;

import com.j2ee.tour.dto.request.RefundUpdateRequest;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Payment;
import com.j2ee.tour.model.Refund;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.RefundRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RefundServiceTest {

    private static final Long PAYMENT_ID = 50L;
    private static final Long REFUND_ID = 70L;

    private PaymentRepository paymentRepository;
    private RefundRepository refundRepository;
    private RefundService refundService;

    private Refund refund;

    @BeforeEach
    void setUp() {
        paymentRepository = mock(PaymentRepository.class);
        refundRepository = mock(RefundRepository.class);
        refundService = new RefundService(paymentRepository, refundRepository);

        Booking booking = new Booking();
        booking.setBookingId(30L);

        Payment payment = new Payment();
        payment.setPaymentId(PAYMENT_ID);
        payment.setBooking(booking);
        payment.setPaymentAmount(new BigDecimal("1000.00"));
        payment.setPaymentStatus("SUCCESS");

        refund = new Refund();
        refund.setRefundId(REFUND_ID);
        refund.setPayment(payment);
        refund.setBooking(booking);
        refund.setRefundAmount(new BigDecimal("300.00"));
        refund.setRefundReason("original reason");
        refund.setRefundRequestedAt(LocalDateTime.of(2026, 11, 30, 10, 0));

        when(refundRepository.findById(REFUND_ID)).thenReturn(Optional.of(refund));
        when(refundRepository.save(any(Refund.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentRepository.findByIdForUpdate(PAYMENT_ID)).thenReturn(Optional.of(payment));
        when(refundRepository.sumReservedRefunds(PAYMENT_ID)).thenReturn(BigDecimal.ZERO);
    }

    @Test
    void requestedCanBeApproved() {
        setStatus("REQUESTED");

        var response = refundService.update(REFUND_ID, status("APPROVED"));

        assertEquals("APPROVED", response.status());
        assertNotNull(response.processedAt());
    }

    @Test
    void requestedCanBeRejected() {
        setStatus("REQUESTED");

        var response = refundService.update(REFUND_ID, status("REJECTED"));

        assertEquals("REJECTED", response.status());
        assertNotNull(response.processedAt());
    }

    @Test
    void approvedCanBeDone() {
        setStatus("APPROVED");

        var response = refundService.update(REFUND_ID, status("DONE"));

        assertEquals("DONE", response.status());
        assertNotNull(response.processedAt());
    }

    @Test
    void approvedCanBeRejected() {
        setStatus("APPROVED");

        var response = refundService.update(REFUND_ID, status("REJECTED"));

        assertEquals("REJECTED", response.status());
        assertNotNull(response.processedAt());
    }

    @Test
    void rejectedCanBeRequestedWithinReservedCap() {
        setStatus("REJECTED");
        when(refundRepository.sumReservedRefunds(PAYMENT_ID))
                .thenReturn(new BigDecimal("500.00"));

        var response = refundService.update(REFUND_ID, status("REQUESTED"));

        assertEquals("REQUESTED", response.status());
        assertNull(response.processedAt());
        verify(paymentRepository).findByIdForUpdate(PAYMENT_ID);
        verify(refundRepository).sumReservedRefunds(PAYMENT_ID);
    }

    @Test
    void doneCannotReturnToRequested() {
        setStatus("DONE");

        assertThrows(IllegalStateException.class,
                () -> refundService.update(REFUND_ID, status("REQUESTED")));

        assertEquals("DONE", refund.getRefundStatus());
    }

    @Test
    void otherIllegalTransitionsAreRejected() {
        assertIllegal("REQUESTED", "DONE");
        assertIllegal("APPROVED", "REQUESTED");
        assertIllegal("REJECTED", "APPROVED");
        assertIllegal("REJECTED", "DONE");
        assertIllegal("DONE", "APPROVED");
        assertIllegal("DONE", "REJECTED");
    }

    @Test
    void rejectedCannotBeRequestedBeyondReservedCap() {
        setStatus("REJECTED");
        when(refundRepository.sumReservedRefunds(PAYMENT_ID))
                .thenReturn(new BigDecimal("800.00"));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> refundService.update(REFUND_ID, status("REQUESTED")));

        assertEquals("Refund amount exceeds payment amount", error.getMessage());
        assertEquals("REJECTED", refund.getRefundStatus());
        verify(paymentRepository).findByIdForUpdate(PAYMENT_ID);
    }

    @Test
    void illegalTransitionIsCheckedBeforeMutatingReasonOrStatus() {
        setStatus("DONE");
        refund.setRefundReason("original reason");

        assertThrows(IllegalStateException.class, () -> refundService.update(REFUND_ID,
                new RefundUpdateRequest("REQUESTED", "should not be stored")));

        assertEquals("DONE", refund.getRefundStatus());
        assertEquals("original reason", refund.getRefundReason());
        verify(refundRepository, never()).save(any(Refund.class));
    }

    @Test
    void listMineScopesQueryToAuthenticatedAccount() {
        when(refundRepository.findByAccountAndBooking(7L, 30L)).thenReturn(java.util.List.of(refund));

        var result = refundService.listMine(7L, 30L);

        assertEquals(1, result.size());
        assertEquals(REFUND_ID, result.get(0).id());
        verify(refundRepository).findByAccountAndBooking(7L, 30L);
    }

    private void assertIllegal(String from, String to) {
        setStatus(from);

        assertThrows(IllegalStateException.class,
                () -> refundService.update(REFUND_ID, status(to)));

        assertEquals(from, refund.getRefundStatus());
    }

    private void setStatus(String status) {
        refund.setRefundStatus(status);
        refund.setRefundProcessedAt(null);
    }

    private RefundUpdateRequest status(String status) {
        return new RefundUpdateRequest(status, null);
    }
}
