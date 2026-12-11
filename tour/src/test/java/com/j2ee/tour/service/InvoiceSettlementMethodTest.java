package com.j2ee.tour.service;

import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Invoice;
import com.j2ee.tour.model.Payment;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.InvoiceRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.PromotionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InvoiceSettlementMethodTest {

    private InvoiceRepository invoiceRepository;
    private PaymentRepository paymentRepository;
    private InvoiceService invoiceService;
    private Booking booking;

    @BeforeEach
    void setUp() {
        invoiceRepository = mock(InvoiceRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        invoiceService = new InvoiceService(invoiceRepository, mock(BookingRepository.class),
                mock(PromotionRepository.class),
                Clock.fixed(Instant.parse("2026-11-05T03:00:00Z"), ZoneOffset.UTC),
                50, null, paymentRepository);

        booking = new Booking();
        booking.setBookingId(30L);
        booking.setBookingTotalAmount(new BigDecimal("1000.00"));
        booking.setBookingDiscountAmount(BigDecimal.ZERO);

        when(invoiceRepository.save(any(Invoice.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Invoice invoice(String status, String paymentMethod) {
        Invoice invoice = new Invoice();
        invoice.setInvoiceId(7L);
        invoice.setBooking(booking);
        invoice.setInvoiceCreatedAt(LocalDateTime.of(2026, 11, 5, 10, 0));
        invoice.setStatus(status);
        invoice.setPaymentMethod(paymentMethod);
        invoice.setDiscountAmount(BigDecimal.ZERO);
        invoice.setTaxAmount(BigDecimal.ZERO);
        invoice.setServiceFee(BigDecimal.ZERO);
        invoice.setTotalAmount(new BigDecimal("1000.00"));
        return invoice;
    }

    private Invoice savedInvoice() {
        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void derivesCashMethodFromLatestSuccessfulPaymentWhenCreatingInvoice() {
        Payment cash = new Payment();
        cash.setPaymentId(50L);
        cash.setPaymentMethod("CASH");
        cash.setPaymentStatus("SUCCESS");
        when(paymentRepository.findFirstByBookingBookingIdAndPaymentStatusOrderByPaymentIdDesc(
                30L, "SUCCESS")).thenReturn(Optional.of(cash));
        when(invoiceRepository.findByBookingIdForUpdate(30L)).thenReturn(Optional.empty());
        when(invoiceRepository.findByBookingBookingId(30L)).thenReturn(Optional.empty());

        var response = invoiceService.createForPaidBooking(booking);

        assertEquals("PAID", response.status());
        assertEquals("CASH", response.paymentMethod());
        assertEquals("CASH", savedInvoice().getPaymentMethod());
    }

    @Test
    void persistsExplicitMockCardMethodOnNewInvoice() {
        when(invoiceRepository.findByBookingIdForUpdate(30L)).thenReturn(Optional.empty());

        var response = invoiceService.createForPaidBooking(booking, "CARD");

        assertEquals("PAID", response.status());
        assertEquals("CARD", response.paymentMethod());
        assertEquals("CARD", savedInvoice().getPaymentMethod());
    }

    @Test
    void unpaidInvoiceFlipsToPaidWithSettlementMethod() {
        Invoice invoice = invoice("UNPAID", null);
        when(invoiceRepository.findByBookingIdForUpdate(30L)).thenReturn(Optional.of(invoice));

        var response = invoiceService.createForPaidBooking(booking, "CASH");

        assertEquals("PAID", invoice.getStatus());
        assertEquals("CASH", invoice.getPaymentMethod());
        assertEquals("CASH", response.paymentMethod());
    }

    @Test
    void paidInvoiceWithMissingMethodIsBackfilled() {
        Invoice invoice = invoice("PAID", null);
        when(invoiceRepository.findByBookingIdForUpdate(30L)).thenReturn(Optional.of(invoice));

        invoiceService.createForPaidBooking(booking, "CASH");

        assertEquals("CASH", invoice.getPaymentMethod());
        verify(invoiceRepository).save(invoice);
    }

    @Test
    void paidInvoiceWithExistingMethodIsNotOverwritten() {
        Invoice invoice = invoice("PAID", "CARD");
        when(invoiceRepository.findByBookingIdForUpdate(30L)).thenReturn(Optional.of(invoice));

        invoiceService.createForPaidBooking(booking, "CASH");

        assertEquals("CARD", invoice.getPaymentMethod());
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void markUnpaidForBookingDowngradesPaidInvoiceAndClearsMethod() {
        Invoice invoice = invoice("PAID", "CASH");
        when(invoiceRepository.findByBookingBookingId(30L)).thenReturn(Optional.of(invoice));

        invoiceService.markUnpaidForBooking(30L);

        assertEquals("UNPAID", invoice.getStatus());
        assertNull(invoice.getPaymentMethod());
        verify(invoiceRepository).save(invoice);
    }

    @Test
    void markUnpaidForBookingLeavesUnpaidInvoiceAlone() {
        Invoice invoice = invoice("UNPAID", null);
        when(invoiceRepository.findByBookingBookingId(30L)).thenReturn(Optional.of(invoice));

        invoiceService.markUnpaidForBooking(30L);

        assertEquals("UNPAID", invoice.getStatus());
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }
}