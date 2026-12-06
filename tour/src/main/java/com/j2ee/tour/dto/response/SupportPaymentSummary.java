package com.j2ee.tour.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SupportPaymentSummary(
        BigDecimal amount,
        String method,
        String status,
        LocalDateTime paidAt) {
}
