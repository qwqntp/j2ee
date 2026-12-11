package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.ApiResponse;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// SEC-01/SEC-02/SEC-06/PAY-03: purpose enforcement, header-only CSRF, public HEAD
// tour reads, and admin-only payment reconcile.
@WebMvcTest(controllers = JwtPurposeCsrfHeadSecurityTest.Probe.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({SecurityConfig.class, JwtPurposeCsrfHeadSecurityTest.Probe.class})
class JwtPurposeCsrfHeadSecurityTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private CurrentAccountService currentAccountService;

    @MockitoBean
    private FixedWindowRateLimiter limiter;

    @MockitoBean
    private AuthCookieService authCookieService;

    private void authenticate(String token, String role) {
        when(jwt.parse(token)).thenReturn(new AuthPrincipal(7L, "demo", role));
        when(currentAccountService.load(7L)).thenReturn(new AuthPrincipal(7L, "demo", role, 1, 1));
    }

    @Test
    void realJwtServiceAcceptsAccessTokenAndRejectsRevalidateToken() {
        JwtService real = new JwtService("01234567890123456789012345678901",
                Duration.ofMinutes(15),
                Clock.fixed(Instant.parse("2026-10-26T00:00:00Z"), ZoneId.of("UTC")));

        assertThat(real.parse(real.issue(7L, "admin", "ROLE_ADMIN")).role()).isEqualTo("ROLE_ADMIN");

        String revalidate = real.issueRevalidateToken(new AuthPrincipal(7L, "admin", "ROLE_ADMIN", 1, 1, 3));
        assertThatThrownBy(() -> real.parse(revalidate))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void revalidateTokenIsRejectedForMeAdminAndAccountsApis() throws Exception {
        when(jwt.parse("revalidate-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer revalidate-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/bookings").header("Authorization", "Bearer revalidate-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/accounts").header("Authorization", "Bearer revalidate-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void normalAccessTokenStillWorksForMe() throws Exception {
        authenticate("access-token", "ROLE_ADMIN");

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer access-token"))
                .andExpect(status().isOk());
    }

    @Test
    void csrfTokenInQueryParameterAloneIsForbiddenButHeaderWorks() throws Exception {
        authenticate("access-1", "ROLE_USER");

        mvc.perform(post("/api/bookings")
                        .cookie(new Cookie("access_token", "access-1"), new Cookie("XSRF-TOKEN", "csrf-1"))
                        .param("_csrf", "csrf-1")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/bookings")
                        .cookie(new Cookie("access_token", "access-1"), new Cookie("XSRF-TOKEN", "csrf-1"))
                        .header("X-XSRF-TOKEN", "csrf-1")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void headTourReadsArePublicLikeGet() throws Exception {
        mvc.perform(head("/api/tours")).andExpect(status().isOk());
        mvc.perform(head("/api/tours/42")).andExpect(status().isOk());
    }

    @Test
    void staffCannotReconcileAdminPaymentsButKeepsSharedPaymentWrite() throws Exception {
        authenticate("staff-token", "ROLE_STAFF");
        mvc.perform(post("/api/admin/payments/1/reconcile").header("Authorization", "Bearer staff-token"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/payments").header("Authorization", "Bearer staff-token"))
                .andExpect(status().isOk());

        authenticate("admin-token", "ROLE_ADMIN");
        mvc.perform(post("/api/admin/payments/1/reconcile").header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk());
    }

    // Test-only handlers isolate the real filter chain from business state.
    @RestController
    static class Probe {
        @GetMapping("/api/auth/me")
        ApiResponse<String> me() { return ApiResponse.success("me"); }

        @GetMapping({"/api/tours", "/api/tours/{id}"})
        ApiResponse<String> tours() { return ApiResponse.success("tours"); }

        @GetMapping("/api/admin/bookings")
        ApiResponse<String> adminBookings() { return ApiResponse.success("allowed"); }

        @GetMapping("/api/accounts")
        ApiResponse<String> accounts() { return ApiResponse.success("allowed"); }

        @PostMapping("/api/bookings")
        ApiResponse<String> createBooking() { return ApiResponse.success("created"); }

        @PostMapping("/api/payments")
        ApiResponse<String> createPayment() { return ApiResponse.success("allowed"); }

        @PostMapping("/api/admin/payments/{id}/reconcile")
        ApiResponse<String> reconcile(@PathVariable Long id) { return ApiResponse.success("allowed"); }
    }
}
