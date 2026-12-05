package com.j2ee.tour.service;

import com.j2ee.tour.messaging.BookingReminderCandidates;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class BookingReminderJobTest {
    private final BookingReminderCandidates candidates = mock(BookingReminderCandidates.class);
    private final BookingReminderService reminders = mock(BookingReminderService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-05T00:00:00Z"),
            ZoneId.of("Asia/Ho_Chi_Minh"));

    @Test
    void scansOnlyCurrentWindowsWithBoundedBatchesAndProcessesBothReminderTypes() {
        when(candidates.paymentCandidates(any(), any(), anyInt())).thenReturn(List.of(1L));
        when(candidates.departureCandidates(any(), any(), anyInt())).thenReturn(List.of(2L));

        new BookingReminderJob(candidates, reminders, clock, true, 30, 15, 24, 40)
                .scheduleReminders();

        LocalDateTime now = LocalDateTime.now(clock);
        verify(candidates).paymentCandidates(now.minusMinutes(30), now.minusMinutes(15), 40);
        verify(candidates).departureCandidates(now, now.plusHours(24), 40);
        verify(reminders).schedulePaymentReminder(1L);
        verify(reminders).scheduleDepartureReminder(2L);
    }

    @Test
    void doesNotSchedulePaymentReminderWhenPaymentHoldIsTooShort() {
        new BookingReminderJob(candidates, reminders, clock, true, 10, 15, 24, 40)
                .scheduleReminders();

        verify(candidates, never()).paymentCandidates(any(), any(), anyInt());
        verify(candidates).departureCandidates(any(), any(), anyInt());
    }

    @Test
    void disabledJobDoesNotQueryOrSchedule() {
        new BookingReminderJob(candidates, reminders, clock, false, 30, 15, 24, 40)
                .scheduleReminders();

        verifyNoInteractions(candidates, reminders);
    }

    @Test
    void continuesAfterOneBookingFailsAndClampsBatchSize() {
        when(candidates.departureCandidates(any(), any(), anyInt())).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("failed")).when(reminders).scheduleDepartureReminder(1L);

        new BookingReminderJob(candidates, reminders, clock, true, 30, 15, 24, 5000)
                .scheduleReminders();

        verify(candidates).departureCandidates(any(), any(), eq(1000));
        verify(reminders).scheduleDepartureReminder(2L);
    }
}
