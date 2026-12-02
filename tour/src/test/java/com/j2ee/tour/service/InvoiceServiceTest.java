package com.j2ee.tour.service;

import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Invoice;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.InvoiceRepository;
import com.j2ee.tour.repository.PromotionRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InvoiceServiceTest {

    private final InvoiceRepository invoiceRepository = mock(InvoiceRepository.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final PromotionRepository promotionRepository = mock(PromotionRepository.class);
    private final InvoiceService service = new InvoiceService(
            invoiceRepository, bookingRepository, promotionRepository,
            Clock.fixed(Instant.parse("2026-11-28T00:00:00Z"), ZoneOffset.UTC), 50);

    private static Invoice invoice(long bookingId) {
        Booking booking = new Booking();
        booking.setBookingId(bookingId);
        Invoice invoice = new Invoice();
        invoice.setInvoiceId(5L);
        invoice.setBooking(booking);
        invoice.setInvoiceCreatedAt(LocalDateTime.of(2026, 11, 28, 0, 0));
        invoice.setStatus("PAID");
        invoice.setDiscountAmount(BigDecimal.ZERO);
        invoice.setTaxAmount(BigDecimal.ZERO);
        invoice.setServiceFee(BigDecimal.ZERO);
        invoice.setTotalAmount(new BigDecimal("100.00"));
        invoice.setPaymentMethod("CARD");
        return invoice;
    }

    @Test
    void customerByBookingUsesTheOwnerScopedLookup() {
        when(invoiceRepository.findOwnedByBooking(7L, 1L)).thenReturn(Optional.of(invoice(7)));

        var response = service.getByBooking(7L, new AuthPrincipal(1L, "user01", "ROLE_USER"));

        assertThat(response.bookingId()).isEqualTo(7L);
        verify(invoiceRepository).findOwnedByBooking(7L, 1L);
        verify(invoiceRepository, never()).findByBookingBookingId(anyLong());
    }

    @Test
    void anotherAccountsInvoiceIsIndistinguishableFromMissing() {
        when(invoiceRepository.findOwnedByBooking(9L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getByBooking(9L, new AuthPrincipal(1L, "user01", "ROLE_USER")))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessage("Invoice not found for booking");
    }

    @Test
    void adminAndStaffKeepTheBroadByBookingLookup() {
        when(invoiceRepository.findByBookingBookingId(7L)).thenReturn(Optional.of(invoice(7)));

        assertThat(service.getByBooking(7L, new AuthPrincipal(2L, "admin", "ROLE_ADMIN")).id())
                .isEqualTo(5L);
        assertThat(service.getByBooking(7L, new AuthPrincipal(3L, "staff", "ROLE_STAFF")).id())
                .isEqualTo(5L);
        verify(invoiceRepository, never()).findOwnedByBooking(anyLong(), anyLong());
    }
}
