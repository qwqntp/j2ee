package com.j2ee.tour.service;

import com.j2ee.tour.integration.VnpayGateway;
import com.j2ee.tour.integration.VnpayQueryClient;
import com.j2ee.tour.messaging.BusinessEmailOutbox;
import com.j2ee.tour.messaging.InAppEventOutbox;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Payment;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class VnpayOutboxIdempotencyTest {
    @Test
    void failedVerifiedIpnQueuesOnlyOnceAndUnresolvedNeverQueues() {
        var bookings = mock(BookingRepository.class);
        var payments = mock(PaymentRepository.class);
        var inapp = mock(InAppEventOutbox.class);
        var booking = new Booking();
        booking.setBookingId(10L);
        var payment = new Payment();
        payment.setPaymentId(22L);
        payment.setPaymentMethod("VNPAY");
        payment.setPaymentStatus("PENDING");
        payment.setPaymentAmount(new BigDecimal("100.00"));
        String reference = "VNP0123456789ABCDEF0123456789ABCDEF";
        when(payments.findVnpayBookingId(reference)).thenReturn(Optional.of(10L));
        when(bookings.findByIdForUpdate(10L)).thenReturn(Optional.of(booking));
        when(payments.findByPaymentProviderTxnId(reference)).thenReturn(Optional.of(payment));
        var vnpay = new VnpayPaymentService(mock(VnpayGateway.class), mock(VnpayQueryClient.class),
                bookings, payments, mock(PaymentService.class), mock(TransactionTemplate.class), Clock.systemUTC(), inapp);
        assertThat(vnpay.applyVerified(reference, 10000L, VnpayGateway.Outcome.UNRESOLVED))
                .isEqualTo(VnpayPaymentService.IpnCode.UNRESOLVED);
        verifyNoInteractions(inapp);
        assertThat(vnpay.applyVerified(reference, 10000L, VnpayGateway.Outcome.FAILED))
                .isEqualTo(VnpayPaymentService.IpnCode.APPLIED);
        assertThat(vnpay.applyVerified(reference, 10000L, VnpayGateway.Outcome.FAILED))
                .isEqualTo(VnpayPaymentService.IpnCode.ALREADY_PROCESSED);
        verify(inapp, times(1)).enqueueBooking(booking, "PAYMENT_FAILED", "PAYMENT_FAILED:22");
    }
    @Test
    void repeatedVerifiedIpnOnlyQueuesOnePaidEvent() {
        var bookings = mock(BookingRepository.class);
        var payments = mock(PaymentRepository.class);
        var outbox = mock(BusinessEmailOutbox.class);
        var invoice = mock(InvoiceService.class);
        var booking = new Booking();
        booking.setBookingId(10L);
        booking.setBookingStatus("PENDING");
        booking.setBookingTotalAmount(new BigDecimal("100.00"));
        var departure = new TourDeparture();
        departure.setDepartureStatus("OPEN");
        booking.setDeparture(departure);
        String reference = "VNP0123456789ABCDEF0123456789ABCDEF";
        var payment = new Payment();
        payment.setBooking(booking);
        payment.setPaymentMethod("VNPAY");
        payment.setPaymentStatus("PENDING");
        payment.setPaymentAmount(new BigDecimal("100.00"));
        when(payments.findVnpayBookingId(reference)).thenReturn(Optional.of(10L));
        when(bookings.findByIdForUpdate(10L)).thenReturn(Optional.of(booking));
        when(payments.findByPaymentProviderTxnId(reference)).thenReturn(Optional.of(payment));
        when(payments.sumSuccessfulPayments(10L)).thenAnswer(call ->
                "SUCCESS".equals(payment.getPaymentStatus()) ? new BigDecimal("100.00") : BigDecimal.ZERO);
        var paymentService = new PaymentService(bookings, payments,
                mock(PaymentSignatureService.class), invoice, Clock.systemUTC(), outbox);
        var vnpay = new VnpayPaymentService(mock(VnpayGateway.class), mock(VnpayQueryClient.class),
                bookings, payments, paymentService, mock(TransactionTemplate.class), Clock.systemUTC(), mock(InAppEventOutbox.class));

        assertThat(vnpay.applyVerified(reference, 10000L, VnpayGateway.Outcome.SUCCESS))
                .isEqualTo(VnpayPaymentService.IpnCode.APPLIED);
        assertThat(vnpay.applyVerified(reference, 10000L, VnpayGateway.Outcome.SUCCESS))
                .isEqualTo(VnpayPaymentService.IpnCode.ALREADY_PROCESSED);
        verify(outbox, times(1)).enqueue(booking, "PAYMENT_SUCCEEDED");
        verify(invoice, times(1)).createForPaidBooking(booking, "VNPAY");
    }
}
