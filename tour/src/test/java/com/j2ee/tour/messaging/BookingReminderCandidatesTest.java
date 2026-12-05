package com.j2ee.tour.messaging;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookingReminderCandidatesTest {
    @Test
    void paymentScanUsesTheDueWindowAndExcludesPaidUnresolvedAndAlreadyScheduledBookings() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LocalDateTime after = LocalDateTime.of(2026, 12, 5, 6, 30);
        LocalDateTime through = after.plusMinutes(15);
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), any()))
                .thenReturn(List.of(12L));

        assertEquals(List.of(12L), new BookingReminderCandidates(jdbc)
                .paymentCandidates(after, through, 50));

        verify(jdbc).query(argThat(sql -> sql.contains("booking_status='PENDING'")
                        && sql.contains("payment_status='SUCCESS'")
                        && sql.contains("payment_method='VNPAY'")
                        && sql.contains("PAYMENT_DEADLINE_REMINDER")
                        && sql.contains("LIMIT ?")),
                any(RowMapper.class), eq(after), eq(through), eq(50));
    }

    @Test
    void departureScanFiltersCancelledDeparturesAndAlreadyQueuedDates() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LocalDateTime now = LocalDateTime.of(2026, 12, 5, 7, 0);
        LocalDateTime dueBy = now.plusHours(24);
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), any()))
                .thenReturn(List.of(42L));

        assertEquals(List.of(42L), new BookingReminderCandidates(jdbc)
                .departureCandidates(now, dueBy, 25));

        verify(jdbc).query(argThat(sql -> sql.contains("booking_status='CONFIRMED'")
                        && sql.contains("departure_status <> 'CANCELLED'")
                        && sql.contains("reminder_reference_at=d.departure_start_date")
                        && sql.contains("DEPARTURE_REMINDER")),
                any(RowMapper.class), eq(now), eq(dueBy), eq(25));
    }
}
