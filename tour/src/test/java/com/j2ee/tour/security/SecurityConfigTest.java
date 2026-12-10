package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.controller.AdminBookingController;
import com.j2ee.tour.controller.AdminController;
import com.j2ee.tour.controller.AdminRatingController;
import com.j2ee.tour.controller.AuthController;
import com.j2ee.tour.controller.BookingController;
import com.j2ee.tour.controller.InvoiceController;
import com.j2ee.tour.controller.InAppNotificationController;
import com.j2ee.tour.controller.MockPaymentController;
import com.j2ee.tour.controller.ProfileController;
import com.j2ee.tour.controller.PspPaymentCallbackController;
import com.j2ee.tour.controller.SupportChatController;
import com.j2ee.tour.controller.TourRatingController;
import com.j2ee.tour.dto.request.AdminBookingFilter;
import com.j2ee.tour.dto.request.PaymentCallbackRequest;
import com.j2ee.tour.dto.request.ChangePasswordRequest;
import com.j2ee.tour.dto.request.CreateBookingRequest;
import com.j2ee.tour.dto.request.ProfileRequest;
import com.j2ee.tour.dto.response.AccountResponse;
import com.j2ee.tour.dto.response.AdminBookingListItem;
import com.j2ee.tour.dto.response.AdminInvoiceListItem;
import com.j2ee.tour.dto.response.InvoiceResponse;
import com.j2ee.tour.dto.response.PaymentResponse;
import com.j2ee.tour.dto.response.ProfileResponse;
import com.j2ee.tour.dto.response.SupportChatResponse;
import com.j2ee.tour.service.AdminBookingQueryService;
import com.j2ee.tour.service.AdminService;
import com.j2ee.tour.service.AdminStatsService;
import com.j2ee.tour.service.AuthService;
import com.j2ee.tour.service.BookingService;
import com.j2ee.tour.service.GoogleAuthService;
import com.j2ee.tour.service.InvoiceService;
import com.j2ee.tour.service.InAppNotificationService;
import com.j2ee.tour.service.PaymentService;
import com.j2ee.tour.service.ProfileService;
import com.j2ee.tour.dto.response.TourRatingResponse;
import com.j2ee.tour.service.SupportChatService;
import com.j2ee.tour.service.TourRatingService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthController.class, AdminController.class,
        AdminBookingController.class, AdminRatingController.class, BookingController.class, InvoiceController.class,
        MockPaymentController.class, ProfileController.class, InAppNotificationController.class,
        PspPaymentCallbackController.class, SupportChatController.class, TourRatingController.class})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class SecurityConfigTest {

    private static final AccountResponse ACCOUNT =
            new AccountResponse(1L, "user01", "user01@example.com", 1, "ROLE_USER");
    private static final String CSRF_TOKEN_PATTERN = "[0-9a-f-]{36}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Environment environment;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private GoogleAuthService googleAuthService;

    @MockitoBean
    private ProfileService profileService;

    @MockitoBean
    private AuthCookieService authCookieService;

    @MockitoBean
    private AdminService adminService;

    @MockitoBean
    private AdminStatsService adminStatsService;

    @MockitoBean
    private AdminBookingQueryService adminBookingQueryService;

    @MockitoBean
    private BookingService bookingService;

    @MockitoBean
    private InvoiceService invoiceService;

    @MockitoBean
    private PaymentService paymentService;

    @MockitoBean
    private InAppNotificationService notifications;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private CurrentAccountService currentAccountService;

    @MockitoBean
    private FixedWindowRateLimiter fixedWindowRateLimiter;

    @MockitoBean
    private SupportChatService supportChatService;

    @MockitoBean
    private TourRatingService ratingService;

    @BeforeEach
    void dbBackedPrincipals() {
        when(currentAccountService.load(1L))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(2L))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN"));
    }

    @Test
    void corsPreflightAllowsFrontendOrigin() throws Exception {
        mockMvc.perform(options("/api/auth/login")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    @Test
    void corsPreflightAllowsCsrfHeader() throws Exception {
        mockMvc.perform(options("/api/bookings")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "x-xsrf-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Headers",
                        org.hamcrest.Matchers.containsStringIgnoringCase("X-XSRF-TOKEN")));
    }

    @Test
    void meWithoutTokenReturnsJson401() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void notificationsRequireAuthenticationAndUseTheJwtRecipient() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count")).andExpect(status().isUnauthorized());
        when(jwtService.parse("user-token")).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(notifications.unread(1L)).thenReturn(3L);
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", "Bearer user-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(3));
        org.mockito.Mockito.doThrow(new NoSuchElementException("Notification not found"))
                .when(notifications).markRead(1L, 99L);
        mockMvc.perform(patch("/api/notifications/99/read").header("Authorization", "Bearer user-token"))
                .andExpect(status().isNotFound());
        verify(notifications).markRead(1L, 99L);
    }

    @Test
    void meWithValidTokenReturnsAccount() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(authService.me(1L)).thenReturn(ACCOUNT);

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer user-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("user01"));
    }

    @Test
    void invalidTokenReturnsJson401() throws Exception {
        when(jwtService.parse("bad-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer bad-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or expired token"));
    }

    @Test
    void userCannotReadAdminAccounts() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get("/api/admin/accounts").header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied"));
    }

    @Test
    void userCannotReadAdminStats() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get("/api/admin/stats").header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied"));
    }

    @Test
    void adminCanReadAdminAccounts() throws Exception {
        when(jwtService.parse("admin-token"))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN"));
        when(adminService.listAccounts(0, 20)).thenReturn(
                new PageResponse<>(List.of(ACCOUNT), 0, 20, 1, 1, true));

        mockMvc.perform(get("/api/admin/accounts").header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].username").value("user01"));
    }

    @Test
    void adminCanReadAdminBookings() throws Exception {
        when(jwtService.parse("admin-token"))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN"));
        when(adminBookingQueryService.list(any(Pageable.class), any(AdminBookingFilter.class)))
                .thenReturn(new PageResponse<>(List.of(new AdminBookingListItem(
                        7L, "BK-7", "Tour", LocalDateTime.now(), LocalDateTime.now(),
                        1, new BigDecimal("100.00"), "PENDING")), 0, 10, 1, 1, true));

        mockMvc.perform(get("/api/admin/bookings")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].bookingCode").value("BK-7"));
    }

    @Test
    void userCannotReadAdminBookings() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get("/api/admin/bookings")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied"));
    }

    @Test
    void anonymousCannotReadAdminBookings() throws Exception {
        mockMvc.perform(get("/api/admin/bookings"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/accounts",
            "/api/account-roles",
            "/api/tour-departures",
            "/api/promotions",
            "/api/payments",
            "/api/invoices",
            "/api/customers",
            "/api/travelers",
            "/api/tour-guides",
            "/api/tour-images",
            "/api/accommodations",
            "/api/travel-vehicles",
            "/api/tourist-destinations"
    })
    void userCannotReadAdminOnlyCrudEndpoints(String path) throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get(path).header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied"));
    }

    @Test
    void userCannotCreatePaymentOrInvokeFakeCallback() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(post("/api/payments")
                        .header("Authorization", "Bearer user-token")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/bookings/1/payments/callback")
                        .header("Authorization", "Bearer user-token")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void userCanPayOwnBookingWithMockCard() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        LocalDateTime now = LocalDateTime.of(2026, 11, 12, 10, 0);
        when(paymentService.payMock(anyLong(), any(AuthPrincipal.class)))
                .thenReturn(new PaymentResponse(9L, 1L, new BigDecimal("1000.00"), "CARD",
                        "MOCK-9", "SUCCESS", now, now));

        mockMvc.perform(post("/api/bookings/1/payments/mock")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.paymentMethod").value("CARD"));
    }

    @Test
    void anonymousCannotUseMockPayment() throws Exception {
        mockMvc.perform(post("/api/bookings/1/payments/mock"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void alreadyStartedDepartureReturns409() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(bookingService.create(any(CreateBookingRequest.class), any(AuthPrincipal.class)))
                .thenThrow(new IllegalStateException("Departure has already started"));

        mockMvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer user-token")
                        .contentType("application/json")
                        .content("{\"departureId\":1,\"guestCount\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Departure has already started"));
    }

    @Test
    void googleSignInEndpointIsPublic() throws Exception {
        when(googleAuthService.signIn("google-id-token"))
                .thenReturn(new AuthService.AuthResult("access-google", "refresh-google", ACCOUNT));
        when(authCookieService.create("refresh-google")).thenReturn(ResponseCookie
                .from(AuthCookieService.COOKIE_NAME, "refresh-google")
                .httpOnly(true).path("/api/auth").build());
        when(authCookieService.createAccess("access-google")).thenReturn(ResponseCookie
                .from(AuthCookieService.ACCESS_COOKIE_NAME, "access-google")
                .httpOnly(true).path("/api").build());

        mockMvc.perform(post("/api/auth/google")
                        .contentType("application/json")
                        .content("{\"idToken\":\"google-id-token\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.containsString("refresh_token=refresh-google")))
                .andExpect(jsonPath("$.data.accessToken").value("access-google"));
    }

    @Test
    void forgotPasswordEndpointIsPublic() throws Exception {
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType("application/json")
                        .content("{\"email\":\"user01@example.com\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void resendVerificationEndpointIsPublic() throws Exception {
        mockMvc.perform(post("/api/auth/resend-verification")
                        .contentType("application/json")
                        .content("{\"email\":\"user01@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message")
                        .value("If the email exists, a verification link has been sent"));
    }

    @Test
    void adminCanReadInvoiceListWithDisplayedFieldsOnly() throws Exception {
        when(jwtService.parse("admin-token"))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN"));
        when(invoiceService.list(any(Pageable.class), eq("PAID"), eq("alice")))
                .thenReturn(new PageResponse<>(List.of(new AdminInvoiceListItem(
                        5L, 7L, LocalDateTime.now(), "PAID", new BigDecimal("100.00"),
                        "CARD", "Alice", "alice@example.com", "BK-7")), 0, 10, 1, 1, true));

        mockMvc.perform(get("/api/invoices?status=PAID&q=alice")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].customerEmail").value("alice@example.com"))
                .andExpect(jsonPath("$.data.content[0].promotionIds").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].customerPhone").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].taxAmount").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].serviceFee").doesNotExist());
    }

    @Test
    void userCannotReadInvoiceList() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get("/api/invoices")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied"));
    }

    @Test
    void anonymousCannotReadInvoiceList() throws Exception {
        mockMvc.perform(get("/api/invoices"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCanReadInvoiceDetailByIdAndBooking() throws Exception {
        when(jwtService.parse("admin-token"))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN"));
        InvoiceResponse response = new InvoiceResponse(5L, 7L, LocalDateTime.now(),
                "PAID", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("100.00"), "CARD", "Alice", "0901234567",
                "alice@example.com", List.of(11L));
        when(invoiceService.get(5L)).thenReturn(response);
        when(invoiceService.getByBooking(7L)).thenReturn(response);

        mockMvc.perform(get("/api/invoices/5")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.promotionIds[0]").value(11));
        mockMvc.perform(get("/api/invoices/by-booking/7")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(5));
    }

    @Test
    void userCannotReadInvoiceDetail() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get("/api/invoices/5")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousCannotReadInvoiceDetail() throws Exception {
        mockMvc.perform(get("/api/invoices/5"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownInvoiceReturnsNotFound() throws Exception {
        when(jwtService.parse("admin-token"))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN"));
        when(invoiceService.get(999L))
                .thenThrow(new NoSuchElementException("Invoice not found"));

        mockMvc.perform(get("/api/invoices/999")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Invoice not found"));
    }

    @Test
    void userCanReadOwnInvoices() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(invoiceService.listMine(anyLong(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0, true));

        mockMvc.perform(get("/api/invoices/me")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void userCanReadOwnProfile() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(profileService.getProfile(1L)).thenReturn(new ProfileResponse(
                null, "user01", "user01@example.com", 0, null, null, null, null, true, false));

        mockMvc.perform(get("/api/profile").header("Authorization", "Bearer user-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("user01"))
                .andExpect(jsonPath("$.data.email").value("user01@example.com"));
    }

    @Test
    void profileRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/profile"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void profileUpdateIgnoresUnknownFields() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(profileService.updateProfile(eq(1L), any(ProfileRequest.class)))
                .thenReturn(new ProfileResponse(7L, "user01", "user01@example.com", 0,
                        "Nguyen Van A", null, null, null, true, false));

        mockMvc.perform(put("/api/profile")
                        .header("Authorization", "Bearer user-token")
                        .contentType("application/json")
                        .content("{\"name\":\"Nguyen Van A\",\"accountId\":999}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Nguyen Van A"));
    }

    @Test
    void changePasswordRotatesRefreshAndCsrfTokens() throws Exception {
        String presentedCsrf = "old-csrf-token";
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(authService.changePassword(eq(1L), any(ChangePasswordRequest.class)))
                .thenReturn(new AuthService.AuthResult("access-2", "refresh-2", ACCOUNT));
        when(authCookieService.create("refresh-2")).thenReturn(ResponseCookie
                .from(AuthCookieService.COOKIE_NAME, "refresh-2")
                .httpOnly(true).path("/api/auth").build());
        when(authCookieService.createAccess("access-2")).thenReturn(ResponseCookie
                .from(AuthCookieService.ACCESS_COOKIE_NAME, "access-2")
                .httpOnly(true).path("/api").build());

        MvcResult result = mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer user-token")
                        .cookie(new jakarta.servlet.http.Cookie(
                                HeaderCsrfTokenRepository.COOKIE_NAME, presentedCsrf))
                        .contentType("application/json")
                        .content("{\"currentPassword\":\"old-password\","
                                + "\"newPassword\":\"new-password\"}"))
                .andExpect(status().isOk())
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.hasItem(
                                org.hamcrest.Matchers.containsString("refresh_token=refresh-2"))))
                .andExpect(jsonPath("$.data.accessToken").value("access-2"))
                .andReturn();

        String rotatedCsrf = JsonPath.read(result.getResponse().getContentAsString(),
                "$.data.csrfToken");
        assertThat(rotatedCsrf).matches(CSRF_TOKEN_PATTERN).isNotEqualTo(presentedCsrf);
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(cookie -> cookie.contains("XSRF-TOKEN=" + rotatedCsrf))
                .noneMatch(cookie -> cookie.contains("XSRF-TOKEN=" + presentedCsrf));
    }

    @Test
    void wrongCurrentPasswordReturnsBadRequest() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(authService.changePassword(eq(1L), any(ChangePasswordRequest.class)))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST,
                        "Current password is incorrect"));

        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer user-token")
                        .contentType("application/json")
                        .content("{\"currentPassword\":\"wrong-password\","
                                + "\"newPassword\":\"new-password\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"));
    }

    @Test
    void publicTourReadDoesNotRequireAuthentication() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get("/api/tours"))
                .andExpect(status().isNotFound());
    }

    @Test
    void userCannotReadBookingPaymentHistory() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get("/api/bookings/42/payments")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void swaggerPathsRequireAuthenticationWhenDisabled() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isUnauthorized());
    }

    @Nested
    @TestPropertySource(properties = {
            "app.swagger.enabled=false",
            "springdoc.api-docs.enabled=false",
            "springdoc.swagger-ui.enabled=false"
    })
    class SwaggerDisabled {

        @Test
        void authAndUiPathsAreUnavailableToAnonymousAndAuthenticatedUsers() throws Exception {
            mockMvc.perform(get("/v3/api-docs"))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/swagger-ui/index.html"))
                    .andExpect(status().isUnauthorized());

            when(jwtService.parse("user-token"))
                    .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
            mockMvc.perform(get("/v3/api-docs")
                            .header("Authorization", "Bearer user-token"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/swagger-ui/index.html")
                            .header("Authorization", "Bearer user-token"))
                    .andExpect(status().isNotFound());
        }

        @Test
        void springdocFlagsResolveToDisabled() {
            assertThat(environment.getProperty("springdoc.api-docs.enabled")).isEqualTo("false");
            assertThat(environment.getProperty("springdoc.swagger-ui.enabled")).isEqualTo("false");
        }
    }

    @Nested
    @TestPropertySource(properties = "app.swagger.enabled=true")
    class SwaggerOptIn {

        @Test
        void swaggerPathsAreNotBlockedWhenEnabled() throws Exception {
            mockMvc.perform(get("/v3/api-docs"))
                    .andExpect(result -> assertThat(result.getResponse().getStatus())
                            .isNotEqualTo(401));
        }
    }

    @Test
    void anonymousCanUsePublicSignedCallback() throws Exception {
        when(paymentService.handlePublicCallback(eq(30L), any(PaymentCallbackRequest.class)))
                .thenReturn(new PaymentResponse(9L, 30L, new BigDecimal("1000.00"), "CARD",
                        "PSP-9", "SUCCESS", LocalDateTime.now(), LocalDateTime.now()));

        mockMvc.perform(post("/api/payments/callback/30")
                        .contentType("application/json")
                        .content("{\"providerTransactionId\":\"PSP-9\",\"amount\":1000.00,"
                                + "\"method\":\"CARD\",\"successful\":true,"
                                + "\"signature\":\"signed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCESS"));
        verify(paymentService).handlePublicCallback(eq(30L), any(PaymentCallbackRequest.class));
    }

    @Test
    void supportChatRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/support/chat")
                        .contentType("application/json")
                        .content("{\"message\":\"Hello?\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void supportChatForbiddenForAdmin() throws Exception {
        when(jwtService.parse("admin-token"))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN"));

        mockMvc.perform(post("/api/support/chat")
                        .header("Authorization", "Bearer admin-token")
                        .contentType("application/json")
                        .content("{\"message\":\"Hello?\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void supportChatAllowsUser() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(supportChatService.chat(any(String.class), any(AuthPrincipal.class)))
                .thenReturn(new SupportChatResponse("Hello", "POLICY", false));

        mockMvc.perform(post("/api/support/chat")
                        .header("Authorization", "Bearer user-token")
                        .contentType("application/json")
                        .content("{\"message\":\"Hello?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer").value("Hello"));
    }

    @Test
    void anonymousCannotReadBookingPaymentHistory() throws Exception {
        mockMvc.perform(get("/api/bookings/42/payments"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anonymousCannotCreateRating() throws Exception {
        mockMvc.perform(post("/api/tours/1/ratings")
                        .contentType("application/json")
                        .content("{\"bookingId\":30,\"rating\":5}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void staffCannotCreateRating() throws Exception {
        when(jwtService.parse("staff-token"))
                .thenReturn(new AuthPrincipal(3L, "staff", "ROLE_STAFF"));
        when(currentAccountService.load(3L))
                .thenReturn(new AuthPrincipal(3L, "staff", "ROLE_STAFF"));

        mockMvc.perform(post("/api/tours/1/ratings")
                        .header("Authorization", "Bearer staff-token")
                        .contentType("application/json")
                        .content("{\"bookingId\":30,\"rating\":5}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void userCanCreateRating() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(ratingService.create(eq(1L), any(), any(AuthPrincipal.class)))
                .thenReturn(new TourRatingResponse(7L, 1L, 5, "Great", "APPROVED", LocalDateTime.now()));

        mockMvc.perform(post("/api/tours/1/ratings")
                        .header("Authorization", "Bearer user-token")
                        .contentType("application/json")
                        .content("{\"bookingId\":30,\"rating\":5,\"comment\":\"Great\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.rating").value(5));
    }

    @Test
    void userCannotListAdminRatings() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(get("/api/admin/ratings").header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void userCannotDeleteAdminRating() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));

        mockMvc.perform(delete("/api/admin/ratings/7").header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousCannotListAdminRatings() throws Exception {
        mockMvc.perform(get("/api/admin/ratings"))
                .andExpect(status().isUnauthorized());
    }
}
