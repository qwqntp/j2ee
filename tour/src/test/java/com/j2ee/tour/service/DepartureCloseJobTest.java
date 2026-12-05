package com.j2ee.tour.service;

import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.repository.TourDepartureRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DepartureCloseJobTest {
    private final TourDepartureRepository departures = mock(TourDepartureRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-05T03:00:00Z"), ZoneOffset.UTC);

    private TourDeparture departure(long id, String status, LocalDateTime start) {
        TourDeparture result = new TourDeparture();
        result.setDepartureId(id);
        result.setDepartureStatus(status);
        result.setDepartureStartDate(start);
        return result;
    }

    @Test
    void disabledDoesNotQuery() {
        new DepartureCloseJob(departures, clock, false, 100).closePastDepartures();
        verifyNoInteractions(departures);
    }

    @Test
    void closesOnlyOpenDeparturesThatStarted() {
        TourDeparture past = departure(1L, "OPEN", LocalDateTime.of(2026, 11, 5, 2, 0));
        when(departures.findByDepartureStatusAndDepartureStartDateBefore(
                eq("OPEN"), eq(LocalDateTime.now(clock)), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(past)));

        new DepartureCloseJob(departures, clock, true, 100).closePastDepartures();

        assertEquals("CLOSED", past.getDepartureStatus());
        verify(departures).save(past);
    }

    @Test
    void clampsBatchSize() {
        when(departures.findByDepartureStatusAndDepartureStartDateBefore(
                eq("OPEN"), eq(LocalDateTime.now(clock)), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        new DepartureCloseJob(departures, clock, true, 0).closePastDepartures();
        org.mockito.ArgumentCaptor<Pageable> page = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(departures).findByDepartureStatusAndDepartureStartDateBefore(
                eq("OPEN"), eq(LocalDateTime.now(clock)), page.capture());
        assertEquals(1, page.getValue().getPageSize());
    }

    @Test
    void doesNotSaveWhenNoPastDeparturesExist() {
        when(departures.findByDepartureStatusAndDepartureStartDateBefore(
                eq("OPEN"), eq(LocalDateTime.now(clock)), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        new DepartureCloseJob(departures, clock, true, 100).closePastDepartures();
        verify(departures, never()).save(any());
    }
}
