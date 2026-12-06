package com.j2ee.tour.dto.response;

import java.time.LocalDate;

public record SupportProfileSummary(
        String username,
        String email,
        String name,
        String phone,
        String address,
        LocalDate dateOfBirth) {
}
