package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.response.AdminStatsResponse;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourRepository;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminStatsService {

    private static final List<String> BOOKING_STATUSES =
            List.of("PENDING", "PAID", "CONFIRMED", "COMPLETED", "CANCELLED");
    private static final int LOW_CAPACITY_REMAINING = 1;
    private static final int TOP_LIMIT = 5;
    private static final int WINDOW_DAYS = 90;

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final TourRepository tourRepository;
    private final TourDepartureRepository departureRepository;
    private final Clock clock;

    // Stats fan out to independent aggregate queries; each runs in its own
    // repository transaction on this pool instead of stacking round trips.
    private final ExecutorService executor = Executors.newFixedThreadPool(8, runnable -> {
        Thread thread = new Thread(runnable, "admin-stats");
        thread.setDaemon(true);
        return thread;
    });

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    public AdminStatsResponse stats() {
        return build(null, null);
    }

    public AdminStatsResponse stats(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "from must be on or before to");
        }
        return build(from, to);
    }

    private AdminStatsResponse build(LocalDate fromDate, LocalDate toDate) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime from = now;
        LocalDateTime to = now.plusDays(WINDOW_DAYS);
        LocalDateTime paymentFrom = fromDate == null ? from : fromDate.atStartOfDay();
        LocalDateTime paymentTo = toDate == null ? to
                : toDate.plusDays(1).atStartOfDay().minusNanos(1);
        LocalDateTime reportFrom = fromDate == null ? now.minusDays(90) : paymentFrom;
        LocalDateTime reportTo = paymentTo;
        PageRequest recentPage = PageRequest.of(0, 5);

        CompletableFuture<List<Object[]>> bookingsFuture = supply(bookingRepository::countByBookingStatusGrouped);
        CompletableFuture<Object[]> paymentsFuture = supply(() -> fromDate == null
                ? paymentRepository.aggregateByPaymentStatus("SUCCESS")
                : paymentRepository.aggregateSuccessfulBetween(paymentFrom, paymentTo));
        CompletableFuture<Object[]> toursFuture = supply(() -> tourRepository.aggregateTourCounts("OPEN"));
        CompletableFuture<Object[]> departuresFuture = supply(
                () -> departureRepository.countUpcomingAggregate(from, to, LOW_CAPACITY_REMAINING));
        CompletableFuture<List<AdminStatsResponse.TourPerformance>> topToursFuture = supply(() ->
                bookingRepository.findTopToursByBookingCount(PageRequest.of(0, TOP_LIMIT)).stream()
                        .limit(TOP_LIMIT)
                        .map(this::toTourPerformance)
                        .toList());
        CompletableFuture<List<AdminStatsResponse.CapacityRisk>> capacityRisksFuture = supply(() ->
                departureRepository.findCapacityRisks(from, LOW_CAPACITY_REMAINING, to).stream()
                        .limit(TOP_LIMIT)
                        .map(this::toCapacityRisk)
                        .toList());
        CompletableFuture<List<AdminStatsResponse.DashboardItem>> recentFuture = supply(
                () -> bookingRepository.findRecentBetween(reportFrom, reportTo, recentPage));
        CompletableFuture<List<AdminStatsResponse.DashboardItem>> failedPaymentsFuture = supply(
                () -> paymentRepository.findFailedBetween(reportFrom, reportTo, recentPage));

        Map<String, Long> bookingsByStatus = new HashMap<>();
        for (String status : BOOKING_STATUSES) {
            bookingsByStatus.put(status, 0L);
        }
        for (Object[] row : await(bookingsFuture)) {
            bookingsByStatus.put((String) row[0], ((Number) row[1]).longValue());
        }

        Object[] paymentRow = singleRow(await(paymentsFuture));
        long successfulPayments = ((Number) paymentRow[0]).longValue();
        BigDecimal successfulRevenue = decimal(paymentRow[1]);
        BigDecimal averageSuccessfulPayment = successfulPayments == 0
                ? BigDecimal.ZERO
                : successfulRevenue.divide(BigDecimal.valueOf(successfulPayments), 2,
                        RoundingMode.HALF_UP);

        Object[] tourRow = singleRow(await(toursFuture));
        Object[] departureRow = singleRow(await(departuresFuture));

        return new AdminStatsResponse(
                now,
                ((Number) tourRow[0]).longValue(),
                ((Number) tourRow[1]).longValue(),
                bookingsByStatus,
                successfulRevenue,
                successfulPayments,
                averageSuccessfulPayment,
                ((Number) departureRow[0]).longValue(),
                ((Number) departureRow[1]).longValue(),
                ((Number) departureRow[2]).longValue(),
                await(topToursFuture),
                await(capacityRisksFuture),
                await(recentFuture),
                await(failedPaymentsFuture));
    }

    // Worker threads run in their own transactions and cannot see an ambient
    // read-write transaction's uncommitted writes, so only fan out for the
    // read-only production path (or no transaction); otherwise stay on this thread.
    private <T> CompletableFuture<T> supply(Supplier<T> supplier) {
        boolean parallel = !TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        return parallel
                ? CompletableFuture.supplyAsync(supplier, executor)
                : CompletableFuture.completedFuture(supplier.get());
    }

    private static <T> T await(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw e;
        }
    }

    // A single aggregate row can arrive wrapped one level deep (row inside Object[]).
    private static Object[] singleRow(Object[] result) {
        if (result.length == 1 && result[0] instanceof Object[] row) {
            return row;
        }
        return result;
    }

    private static BigDecimal decimal(Object value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
    }

    private AdminStatsResponse.TourPerformance toTourPerformance(Object[] row) {
        return new AdminStatsResponse.TourPerformance(
                (Long) row[0],
                (String) row[1],
                ((Number) row[2]).longValue(),
                decimal(row[3]));
    }

    private AdminStatsResponse.CapacityRisk toCapacityRisk(Object[] row) {
        return new AdminStatsResponse.CapacityRisk(
                ((Number) row[0]).longValue(),
                ((Number) row[1]).longValue(),
                (String) row[2],
                (LocalDateTime) row[3],
                ((Number) row[4]).intValue(),
                ((Number) row[5]).intValue(),
                (String) row[6]);
    }
}
