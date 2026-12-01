package com.j2ee.tour.service;

import com.j2ee.tour.dto.response.AdminTourRatingResponse;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TourRatingRepository;
import com.j2ee.tour.repository.TourRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminRatingFilterTest {
    private final TourRatingRepository ratings = mock(TourRatingRepository.class);
    private final TourRatingService service = new TourRatingService(ratings,
            mock(BookingRepository.class), mock(TourRepository.class),
            Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));

    @Test
    void statusAndTourFiltersUsePagedQueries() {
        Pageable page = PageRequest.of(1, 10);
        when(ratings.findByTourTourIdAndRatingStatus(eq(7L), eq("PENDING"), eq(page)))
                .thenReturn(new PageImpl<>(List.of()));

        var result = service.listAll(page, "PENDING", 7L);

        assertThat(result.content()).isEmpty();
        verify(ratings).findByTourTourIdAndRatingStatus(7L, "PENDING", page);
    }
}
