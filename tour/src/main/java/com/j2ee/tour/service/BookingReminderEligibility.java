package com.j2ee.tour.service;

import com.j2ee.tour.model.Booking;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.integration.VnpayGateway;
import com.j2ee.tour.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingReminderEligibility {
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final Clock clock;
    private final long holdMinutes;
    private final long paymentLeadMinutes;
    private final long departureLeadHours;

    public BookingReminderEligibility(BookingRepository bookings, PaymentRepository payments, Clock clock,
                                      @Value("${app.booking.hold-minutes:30}") long holdMinutes,
                                      @Value("${app.booking.payment-reminder-lead-minutes:15}") long paymentLeadMinutes,
                                      @Value("${app.booking.departure-reminder-lead-hours:24}") long departureLeadHours) {
        this.bookings = bookings;
        this.payments = payments;
        this.clock = clock;
        this.holdMinutes = Math.max(1, holdMinutes);
        this.paymentLeadMinutes = Math.max(1, paymentLeadMinutes);
        this.departureLeadHours = Math.max(1, departureLeadHours);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Booking> findEligiblePaymentBooking(Long bookingId) {
        return bookings.findByIdForUpdate(bookingId)
                .filter(booking -> booking.getAccount() != null
                        && booking.getAccount().getAccountId() != null
                        && paymentEligible(booking, LocalDateTime.now(clock)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Booking> findEligibleDepartureBooking(Long bookingId) {
        return bookings.findByIdForUpdate(bookingId)
                .filter(booking -> booking.getAccount() != null
                        && booking.getAccount().getAccountId() != null
                        && departureEligible(booking, booking.getDeparture() == null
                                ? null : booking.getDeparture().getDepartureStartDate(),
                                LocalDateTime.now(clock)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isEligibleForInApp(String eventType, Long bookingId, Long recipientId,
                                      LocalDateTime referenceAt) {
        if (recipientId == null) return false;
        return bookings.findByIdForUpdate(bookingId)
                .filter(booking -> booking.getAccount() != null
                        && recipientId.equals(booking.getAccount().getAccountId()))
                .filter(booking -> eligible(booking, eventType, referenceAt, LocalDateTime.now(clock)))
                .isPresent();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isEligibleForEmail(String eventType, Long bookingId, String recipient,
                                      LocalDateTime referenceAt) {
        if (recipient == null || recipient.isBlank()) return false;
        return bookings.findByIdForUpdate(bookingId)
                .filter(booking -> booking.getAccount() != null
                        && recipient.equals(booking.getAccount().getAccountEmail()))
                .filter(booking -> eligible(booking, eventType, referenceAt, LocalDateTime.now(clock)))
                .isPresent();
    }

    private boolean eligible(Booking booking, String eventType, LocalDateTime referenceAt,
                             LocalDateTime now) {
        return switch (eventType) {
            case "PAYMENT_DEADLINE_REMINDER" -> paymentEligible(booking, now);
            case "DEPARTURE_REMINDER" -> departureEligible(booking, referenceAt, now);
            default -> false;
        };
    }

    private boolean paymentEligible(Booking booking, LocalDateTime now) {
        if (!"PENDING".equals(booking.getBookingStatus()) || booking.getBookingCreatedAt() == null
                || booking.getBookingTotalAmount() == null || holdMinutes <= paymentLeadMinutes) {
            return false;
        }
        LocalDateTime deadline = booking.getBookingCreatedAt().plusMinutes(holdMinutes);
        if (!deadline.isAfter(now) || deadline.isAfter(now.plusMinutes(paymentLeadMinutes))) {
            return false;
        }
        BigDecimal paid = payments.sumSuccessfulPayments(booking.getBookingId());
        return paid != null && paid.compareTo(booking.getBookingTotalAmount()) < 0
                && !payments.existsUnresolvedVnpayAttempt(booking.getBookingId(), now.minus(VnpayGateway.PAYMENT_WINDOW));
    }

    private boolean departureEligible(Booking booking, LocalDateTime referenceAt, LocalDateTime now) {
        if (!"CONFIRMED".equals(booking.getBookingStatus()) || referenceAt == null
                || booking.getDeparture() == null
                || "CANCELLED".equals(booking.getDeparture().getDepartureStatus())) {
            return false;
        }
        LocalDateTime start = booking.getDeparture().getDepartureStartDate();
        return referenceAt.equals(start) && start != null && start.isAfter(now)
                && !start.isAfter(now.plusHours(departureLeadHours));
    }
}
