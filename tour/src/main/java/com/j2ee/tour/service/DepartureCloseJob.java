package com.j2ee.tour.service;

import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.repository.TourDepartureRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

/** Closes departures whose start date has passed so they cannot be booked. */
@Component
public class DepartureCloseJob {
    private static final Logger log = LoggerFactory.getLogger(DepartureCloseJob.class);
    private final TourDepartureRepository departures;
    private final Clock clock;
    private final boolean enabled;
    private final int batchSize;

    public DepartureCloseJob(TourDepartureRepository departures, Clock clock,
                             @Value("${app.departure.close-job-enabled:true}") boolean enabled,
                             @Value("${app.departure.close-batch-size:100}") int batchSize) {
        this.departures = departures;
        this.clock = clock;
        this.enabled = enabled;
        this.batchSize = Math.max(1, Math.min(batchSize, 1000));
    }

    @Scheduled(fixedDelayString = "${app.departure.close-interval-ms:60000}")
    public void closePastDepartures() {
        if (!enabled) return;
        LocalDateTime now = LocalDateTime.now(clock);
        for (TourDeparture departure : departures.findByDepartureStatusAndDepartureStartDateBefore(
                "OPEN", now, PageRequest.of(0, batchSize))) {
            departure.setDepartureStatus("CLOSED");
            departures.save(departure);
            log.info("Closed past departure {}", departure.getDepartureId());
        }
    }
}
