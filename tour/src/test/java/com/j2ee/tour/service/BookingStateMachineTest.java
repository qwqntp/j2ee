package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BookingStateMachineTest {

    @Test
    void cancelledBookingCannotReturnToPending() {
        assertConflict("CANCELLED", "PENDING");
    }

    @Test
    void completedBookingCannotReturnToPaid() {
        assertConflict("COMPLETED", "PAID");
    }

    @Test
    void pendingBookingCannotJumpToCompleted() {
        assertConflict("PENDING", "COMPLETED");
    }

    @Test
    void paidBookingCanMoveToConfirmed() {
        assertDoesNotThrow(() -> BookingStateMachine.assertTransition("PAID", "CONFIRMED"));
    }

    @Test
    void allAllowedTransitionsAreAccepted() {
        assertDoesNotThrow(() -> {
            BookingStateMachine.assertTransition("PENDING", "PAID");
            BookingStateMachine.assertTransition("PENDING", "CANCELLED");
            BookingStateMachine.assertTransition("PAID", "CONFIRMED");
            BookingStateMachine.assertTransition("CONFIRMED", "COMPLETED");
        });
    }

    @Test
    void sameStatusIsNoOpEvenForTerminalStatuses() {
        assertDoesNotThrow(() -> {
            BookingStateMachine.assertTransition("COMPLETED", "COMPLETED");
            BookingStateMachine.assertTransition("CANCELLED", "CANCELLED");
        });
    }

    @Test
    void paidAndConfirmedBookingsCannotBeCancelledThroughGenericPut() {
        assertConflict("PAID", "CANCELLED");
        assertConflict("CONFIRMED", "CANCELLED");
    }

    @Test
    void terminalStatusesRejectAnyChange() {
        assertConflict("COMPLETED", "CANCELLED");
        assertConflict("CANCELLED", "CONFIRMED");
    }

    private void assertConflict(String from, String to) {
        ApiException error = assertThrows(ApiException.class,
                () -> BookingStateMachine.assertTransition(from, to));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
    }
}
