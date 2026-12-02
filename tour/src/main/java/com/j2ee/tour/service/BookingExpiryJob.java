package com.j2ee.tour.service;

import com.j2ee.tour.repository.BookingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Component
public class BookingExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(BookingExpiryJob.class);
    private final BookingRepository bookings;
    private final BookingExpiryService expiry;
    private final Clock clock;
    private final boolean enabled;
    private final long holdMinutes;
    private final int batchSize;

    public BookingExpiryJob(BookingRepository bookings, BookingExpiryService expiry, Clock clock,
                            @Value("${app.booking.expiry-job-enabled:false}") boolean enabled,
                            @Value("${app.booking.hold-minutes:30}") long holdMinutes,
                            @Value("${app.booking.expiry-batch-size:100}") int batchSize) {
        this.bookings = bookings;
        this.expiry = expiry;
        this.clock = clock;
        this.enabled = enabled;
        this.holdMinutes = Math.max(1, holdMinutes);
        this.batchSize = Math.max(1, Math.min(batchSize, 1000));
    }

    @Scheduled(fixedDelayString = "${app.booking.expiry-interval-ms:60000}")
    public void expire() {
        if (!enabled) return;
        LocalDateTime cutoff = LocalDateTime.now(clock).minusMinutes(holdMinutes);
        for (Long id : bookings.findExpiryCandidates(cutoff, PageRequest.of(0, batchSize))) {
            try {
                if (expiry.expirePending(id, cutoff)) log.info("Expired pending booking {}", id);
            } catch (RuntimeException ex) {
                log.warn("Could not expire pending booking {}", id, ex);
            }
        }
    }
}
