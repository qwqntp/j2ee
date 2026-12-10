package com.j2ee.tour.service;

import com.j2ee.tour.repository.BookingRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class BookingExpiryJobTest {
    private final BookingRepository bookings = mock(BookingRepository.class);
    private final BookingExpiryService expiry = mock(BookingExpiryService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-05T03:00:00Z"), ZoneOffset.UTC);

    @Test
    void disabledDoesNotQuery() {
        new BookingExpiryJob(bookings, expiry, clock, false, 30, 100).expire();
        verifyNoInteractions(bookings, expiry);
    }

    @Test
    void clampsPropertiesAndContinuesAfterFailure() {
        when(bookings.findExpiryCandidates(any(), any(Pageable.class))).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("failed")).when(expiry).expirePending(eq(1L), any());
        new BookingExpiryJob(bookings, expiry, clock, true, 0, 5000).expire();
        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(bookings).findExpiryCandidates(cutoff.capture(), page.capture());
        assertEquals(LocalDateTime.now(clock).minusMinutes(1), cutoff.getValue());
        assertEquals(1000, page.getValue().getPageSize());
        verify(expiry).expirePending(2L, cutoff.getValue());
    }

    @Test
    void clampsBatchMinimum() {
        new BookingExpiryJob(bookings, expiry, clock, true, 30, 0).expire();
        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(bookings).findExpiryCandidates(any(), page.capture());
        assertEquals(1, page.getValue().getPageSize());
    }
}
