package com.j2ee.tour.service;

import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BookingExpiryServiceTest {
    @Test
    void writesAuditOnlyWhenBookingExpires() {
        BookingService bookings = mock(BookingService.class);
        AuditLogService audit = mock(AuditLogService.class);
        BookingExpiryService service = new BookingExpiryService(bookings, audit);
        LocalDateTime cutoff = LocalDateTime.of(2026, 11, 5, 2, 0);
        when(bookings.expirePending(1L, cutoff)).thenReturn(true, false);
        assertTrue(service.expirePending(1L, cutoff));
        assertFalse(service.expirePending(1L, cutoff));
        verify(audit, times(1)).record("BOOKING", 1L, "BOOKING_EXPIRED", null, null);
    }
}
