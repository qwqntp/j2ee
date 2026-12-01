package com.j2ee.tour.service;

import com.j2ee.tour.repository.PaymentRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RevenueByTourTest {
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final RevenueReportService service = new RevenueReportService(payments);

    @Test
    void perTourCsvNeutralizesFormulaPrefixes() {
        when(payments.successfulByTour(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(List.<Object[]>of(new Object[]{7L, "=SUM(A1)", new BigDecimal("10.00")}));

        String csv = service.byTourCsv(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));

        assertThat(csv).contains("'=SUM(A1)").doesNotContain(",=SUM(A1)");
    }

    @Test
    void byTourTotalsAndUsesInclusiveDateBoundaries() {
        when(payments.successfulByTour(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(List.<Object[]>of(new Object[]{7L, "Ha Long", new BigDecimal("250.00")}));

        var rows = service.byTour(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).tourId()).isEqualTo(7L);
        assertThat(rows.get(0).revenue()).isEqualByComparingTo("250.00");
        verify(payments).successfulByTour(
                LocalDateTime.of(2026, 11, 1, 0, 0),
                LocalDateTime.of(2026, 11, 30, 23, 59, 59, 999_999_999));
    }
}
