package com.j2ee.tour.service;

import com.j2ee.tour.dto.response.BookingResponse;
import com.j2ee.tour.dto.response.SupportBookingSummary;
import com.j2ee.tour.dto.response.SupportPaymentSummary;
import com.j2ee.tour.dto.response.SupportProfileSummary;
import com.j2ee.tour.security.AuthPrincipal;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;

public class SupportAccountTools {

    private final BookingService bookingService;
    private final ProfileService profileService;
    private final PaymentService paymentService;
    private final AuthPrincipal principal;

    public SupportAccountTools(BookingService bookingService, ProfileService profileService,
                               PaymentService paymentService, AuthPrincipal principal) {
        this.bookingService = bookingService;
        this.profileService = profileService;
        this.paymentService = paymentService;
        this.principal = principal;
    }

    @Tool(description = "List recent bookings for the signed-in customer. Returns at most 10 bookings.")
    public Object getMyBookings() {
        try {
            return bookingService.list(
                    PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "bookingCreatedAt")), principal)
                    .content().stream().map(SupportAccountTools::toSummary).toList();
        } catch (RuntimeException ex) {
            return "Bookings unavailable";
        }
    }

    @Tool(description = "Get one booking for the signed-in customer by booking code.")
    public Object getMyBooking(
            @ToolParam(description = "Booking code of the signed-in customer's booking") String bookingCode) {
        try {
            return toSummary(bookingService.getByCode(bookingCode, principal));
        } catch (RuntimeException ex) {
            return "Booking not found";
        }
    }

    @Tool(description = "List payments for a booking owned by the signed-in customer, by booking code.")
    public Object getMyPayments(
            @ToolParam(description = "Booking code of the signed-in customer's booking") String bookingCode) {
        try {
            BookingResponse booking = bookingService.getByCode(bookingCode, principal);
            var payments = paymentService.findByBooking(booking.id());
            if (payments == null) {
                return List.of();
            }
            return payments.stream()
                    .map(payment -> new SupportPaymentSummary(
                            payment.amount(), payment.paymentMethod(), payment.status(), payment.paidAt()))
                    .toList();
        } catch (RuntimeException ex) {
            return "Payments unavailable";
        }
    }

    @Tool(description = "Get the profile of the signed-in customer.")
    public Object getMyProfile() {
        try {
            var row = profileService.getProfile(principal.id());
            return new SupportProfileSummary(
                    row.username(), row.email(), row.name(), row.phone(), row.address(), row.dateOfBirth());
        } catch (RuntimeException ex) {
            return "Profile unavailable";
        }
    }

    private static SupportBookingSummary toSummary(BookingResponse row) {
        return new SupportBookingSummary(
                row.bookingCode(),
                row.tour() == null ? null : row.tour().tourName(),
                row.tour() == null ? null : row.tour().startDate(),
                row.guestCount(),
                row.totalAmount(),
                row.status());
    }
}
