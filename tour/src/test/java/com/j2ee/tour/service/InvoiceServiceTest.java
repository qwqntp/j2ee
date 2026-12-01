package com.j2ee.tour.service;

import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Invoice;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.InvoiceRepository;
import com.j2ee.tour.repository.PromotionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InvoiceServiceTest {

    private InvoiceRepository invoiceRepository;
    private InvoiceService invoiceService;

    @BeforeEach
    void setUp() {
        invoiceRepository = mock(InvoiceRepository.class);
        invoiceService = new InvoiceService(
                invoiceRepository,
                mock(BookingRepository.class),
                mock(PromotionRepository.class),
                Clock.fixed(Instant.parse("2026-11-05T03:00:00Z"), ZoneOffset.UTC),
                50);
    }

    @Test
    void voidForBookingMarksTheSingleInvoiceVoid() {
        Invoice invoice = invoice();
        when(invoiceRepository.findByBookingBookingId(30L)).thenReturn(Optional.of(invoice));
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> invocation.getArgument(0));

        invoiceService.voidForBooking(30L);

        assertEquals("VOID", invoice.getStatus());
        verify(invoiceRepository).save(invoice);
    }

    @Test
    void voidForBookingIsNoopWhenThereIsNoInvoice() {
        when(invoiceRepository.findByBookingBookingId(30L)).thenReturn(Optional.empty());

        invoiceService.voidForBooking(30L);

        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    private Invoice invoice() {
        Booking booking = new Booking();
        booking.setBookingId(30L);

        Invoice invoice = new Invoice();
        invoice.setInvoiceId(7L);
        invoice.setBooking(booking);
        invoice.setInvoiceCreatedAt(LocalDateTime.of(2026, 11, 5, 10, 0));
        invoice.setStatus("PAID");
        invoice.setDiscountAmount(BigDecimal.ZERO);
        invoice.setTaxAmount(BigDecimal.ZERO);
        invoice.setServiceFee(BigDecimal.ZERO);
        invoice.setTotalAmount(new BigDecimal("1000.00"));
        return invoice;
    }
}
