package com.j2ee.tour.service;

import com.j2ee.tour.messaging.BookingReminderCandidates;
import java.time.Clock;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BookingReminderJob {
    private static final Logger log = LoggerFactory.getLogger(BookingReminderJob.class);
    private final BookingReminderCandidates candidates;
    private final BookingReminderService reminders;
    private final Clock clock;
    private final boolean enabled;
    private final long holdMinutes;
    private final long paymentLeadMinutes;
    private final long departureLeadHours;
    private final int batchSize;

    public BookingReminderJob(BookingReminderCandidates candidates, BookingReminderService reminders,
                              Clock clock,
                              @Value("${app.booking.reminders-enabled:false}") boolean enabled,
                              @Value("${app.booking.hold-minutes:30}") long holdMinutes,
                              @Value("${app.booking.payment-reminder-lead-minutes:15}") long paymentLeadMinutes,
                              @Value("${app.booking.departure-reminder-lead-hours:24}") long departureLeadHours,
                              @Value("${app.booking.reminders-batch-size:100}") int batchSize) {
        this.candidates = candidates;
        this.reminders = reminders;
        this.clock = clock;
        this.enabled = enabled;
        this.holdMinutes = Math.max(1, holdMinutes);
        this.paymentLeadMinutes = Math.max(1, paymentLeadMinutes);
        this.departureLeadHours = Math.max(1, departureLeadHours);
        this.batchSize = Math.max(1, Math.min(batchSize, 1000));
    }

    @Scheduled(fixedDelayString = "${app.booking.reminders-interval-ms:60000}")
    public void scheduleReminders() {
        if (!enabled) return;
        LocalDateTime now = LocalDateTime.now(clock);
        if (holdMinutes > paymentLeadMinutes) {
            LocalDateTime earliestDeadline = now.minusMinutes(holdMinutes);
            LocalDateTime latestDeadline = earliestDeadline.plusMinutes(paymentLeadMinutes);
            process(candidates.paymentCandidates(earliestDeadline, latestDeadline, batchSize), true);
        }
        process(candidates.departureCandidates(now, now.plusHours(departureLeadHours), batchSize), false);
    }

    private void process(Iterable<Long> bookingIds, boolean paymentReminder) {
        for (Long bookingId : bookingIds) {
            try {
                if (paymentReminder) reminders.schedulePaymentReminder(bookingId);
                else reminders.scheduleDepartureReminder(bookingId);
            } catch (RuntimeException failure) {
                log.warn("Could not schedule booking reminder for booking {}", bookingId, failure);
            }
        }
    }
}
