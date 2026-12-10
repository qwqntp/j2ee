package com.j2ee.tour.service;

import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.response.BookingResponse;
import com.j2ee.tour.dto.response.PaymentResponse;
import com.j2ee.tour.dto.response.ProfileResponse;
import com.j2ee.tour.dto.response.SupportPaymentSummary;
import com.j2ee.tour.security.AuthPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.data.domain.Pageable;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.regex.Pattern;

import static com.j2ee.tour.support.ToolReflection.toolNames;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SupportAccountToolsTest {

    private final BookingService bookingService = mock(BookingService.class);
    private final ProfileService profileService = mock(ProfileService.class);
    private final PaymentService paymentService = mock(PaymentService.class);
    private final AuthPrincipal principal = new AuthPrincipal(7L, "customer", "ROLE_USER");
    private final SupportAccountTools tools =
            new SupportAccountTools(bookingService, profileService, paymentService, principal);

    @Test
    void bookingsUseTheAuthenticatedPrincipal() {
        when(bookingService.list(any(Pageable.class), eq(principal)))
                .thenReturn(new PageResponse<>(List.of(), 0, 10, 0, 0, true));

        Object result = tools.getMyBookings();

        assertThat(result).isEqualTo(List.of());
        verify(bookingService).list(any(Pageable.class), eq(principal));
    }

    @Test
    void profileUsesOnlyThePrincipalId() {
        when(profileService.getProfile(7L)).thenReturn(new ProfileResponse(
                1L, "customer", "customer@example.com", 1, "Customer",
                "0900000000", "1 Street", LocalDate.of(1990, 1, 1), true, false));

        tools.getMyProfile();

        verify(profileService).getProfile(7L);
    }

    @Test
    void anotherCustomersBookingCodeIsNeverResolvedWithoutThePrincipal() {
        when(bookingService.getByCode("OTHER", principal))
                .thenThrow(new NoSuchElementException("Booking not found"));

        Object result = tools.getMyBooking("OTHER");

        assertThat(result).isEqualTo("Booking not found");
        verify(bookingService).getByCode("OTHER", principal);
    }

    @Test
    void paymentsForAnotherCustomersBookingCodeAreUnavailableAndTouchNoPayments() {
        when(bookingService.getByCode("OTHER", principal))
                .thenThrow(new NoSuchElementException("Booking not found"));

        Object result = tools.getMyPayments("OTHER");

        assertThat(result).isEqualTo("Payments unavailable");
        verify(bookingService).getByCode("OTHER", principal);
        verifyNoInteractions(paymentService);
    }

    @Test
    void paymentsExposeOnlyAmountMethodStatusAndPaidAt() {
        BookingResponse booking = new BookingResponse(42L, "MINE", null, null, 7L, null,
                1, null, null, null, null, "PAID", null, List.of(), null);
        LocalDateTime paidAt = LocalDateTime.of(2026, 1, 1, 10, 0);
        when(bookingService.getByCode("MINE", principal)).thenReturn(booking);
        when(paymentService.findByBooking(42L)).thenReturn(List.of(new PaymentResponse(
                99L, 42L, new BigDecimal("100000"), "CARD", "TXN-1", "SUCCESS", paidAt, paidAt)));

        Object result = tools.getMyPayments("MINE");

        verify(bookingService).getByCode("MINE", principal);
        verify(paymentService).findByBooking(42L);
        assertThat(result).isInstanceOf(List.class);
        List<?> rows = (List<?>) result;
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).isInstanceOf(SupportPaymentSummary.class);
        SupportPaymentSummary summary = (SupportPaymentSummary) rows.get(0);
        assertThat(summary.amount()).isEqualByComparingTo(new BigDecimal("100000"));
        assertThat(summary.method()).isEqualTo("CARD");
        assertThat(summary.status()).isEqualTo("SUCCESS");
        assertThat(summary.paidAt()).isEqualTo(paidAt);
        assertThat(Arrays.stream(SupportPaymentSummary.class.getRecordComponents())
                .map(c -> c.getName()).toList())
                .containsExactly("amount", "method", "status", "paidAt");
    }

    @Test
    void accountToolSignaturesAcceptNoAccountOrCustomerId() {
        for (Method method : SupportAccountTools.class.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Tool.class)) {
                assertThat(Arrays.stream(method.getParameterTypes()).toList())
                        .allMatch(String.class::equals);
            }
        }
    }

    @Test
    void onlyReadOnlyAccountToolsAreExposed() {
        assertThat(toolNames(SupportAccountTools.class))
                .containsExactlyInAnyOrder("getMyBookings", "getMyBooking", "getMyPayments", "getMyProfile");
    }

    @Test
    void exactlySevenReadOnlyToolsExistAcrossBothToolClasses() {
        Set<String> union = new LinkedHashSet<>(toolNames(SupportTourTools.class));
        union.addAll(toolNames(SupportAccountTools.class));

        assertThat(union).containsExactlyInAnyOrder(
                "searchTours", "getTourDetails", "listTourDepartures",
                "getMyBookings", "getMyBooking", "getMyPayments", "getMyProfile");
        assertThat(union).noneMatch(name ->
                Pattern.compile("(?i)^(create|update|cancel|pay|confirm|complete|delete).*").matcher(name).matches());
    }
}
