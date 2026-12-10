package com.j2ee.tour.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SupportBookingSummary(
        String bookingCode,
        String tourName,
        LocalDateTime startDate,
        Integer guestCount,
        BigDecimal totalAmount,
        String status) {
}
