package com.j2ee.tour.service;

import com.j2ee.tour.dto.response.AdminStatsResponse;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminDashboardWindowTest {
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-12-01T00:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));

    @Mock private BookingRepository bookingRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private TourRepository tourRepository;
    @Mock private TourDepartureRepository departureRepository;

    @Test
    void dateWindowScopesRecentBookingsAndFailedPayments() {
        AdminStatsService service = new AdminStatsService(bookingRepository, paymentRepository,
                tourRepository, departureRepository, CLOCK);
        when(bookingRepository.findRecentBetween(any(LocalDateTime.class), any(LocalDateTime.class),
                any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(List.of(new AdminStatsResponse.DashboardItem(
                        3L, "BK-3", BigDecimal.TEN, "PENDING", LocalDateTime.of(2026, 11, 20, 10, 0))));
        when(paymentRepository.findFailedBetween(any(LocalDateTime.class), any(LocalDateTime.class),
                any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(List.of());
        when(bookingRepository.countByBookingStatusGrouped()).thenReturn(List.of());
        when(paymentRepository.aggregateSuccessfulBetween(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(new Object[]{0L, BigDecimal.ZERO});
        when(tourRepository.aggregateTourCounts("OPEN")).thenReturn(new Object[]{0L, 0L});
        when(departureRepository.countUpcomingAggregate(any(LocalDateTime.class), any(LocalDateTime.class), eq(1)))
                .thenReturn(new Object[]{0L, 0L, 0L});

        AdminStatsResponse stats = service.stats(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));

        assertThat(stats.recentBookings()).hasSize(1);
        assertThat(stats.recentBookings().get(0).label()).isEqualTo("BK-3");
        verify(bookingRepository).findRecentBetween(eq(LocalDateTime.of(2026, 11, 1, 0, 0)),
                eq(LocalDateTime.of(2026, 11, 30, 23, 59, 59, 999_999_999)),
                any(org.springframework.data.domain.Pageable.class));
    }
}
