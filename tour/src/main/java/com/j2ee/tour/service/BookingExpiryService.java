package com.j2ee.tour.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class BookingExpiryService {
    private final BookingService bookings;
    private final AuditLogService audit;

    public BookingExpiryService(BookingService bookings, AuditLogService audit) {
        this.bookings = bookings;
        this.audit = audit;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expirePending(Long id, LocalDateTime cutoff) {
        if (!bookings.expirePending(id, cutoff)) return false;
        audit.record("BOOKING", id, "BOOKING_EXPIRED", null, null);
        return true;
    }
}
