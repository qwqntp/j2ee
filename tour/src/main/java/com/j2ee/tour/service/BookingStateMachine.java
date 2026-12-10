package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import org.springframework.http.HttpStatus;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Booking status transitions accepted by the generic update endpoint. The
 * dedicated payment, confirm, complete and cancel endpoints keep
 * their own guards; this validator closes the status-jumping loophole in PUT.
 * Paid and confirmed bookings cannot be cancelled because refund support
 * was removed.
 */
public final class BookingStateMachine {

    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "PENDING", Set.of("PAID", "CANCELLED"),
            "PAID", Set.of("CONFIRMED"),
            "CONFIRMED", Set.of("COMPLETED")
    );

    private BookingStateMachine() {
    }

    public static void assertTransition(String from, String to) {
        if (Objects.equals(from, to)) {
            return;
        }
        Set<String> targets = ALLOWED_TRANSITIONS.get(from);
        if (targets == null || !targets.contains(to)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Invalid booking status transition: " + from + " -> " + to);
        }
    }
}
