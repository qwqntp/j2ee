package com.j2ee.tour.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailVerificationFilterTest {

    private final JwtService jwtService = mock(JwtService.class);
    private final CurrentAccountService currentAccountService = mock(CurrentAccountService.class);
    private final AuthCookieService authCookieService = mock(AuthCookieService.class);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private JwtAuthenticationFilter filter(boolean required) {
        return new JwtAuthenticationFilter(jwtService, currentAccountService, authCookieService,
                new ObjectMapper(), required);
    }

    private MockHttpServletResponse invoke(JwtAuthenticationFilter filter, String path,
                                           AuthPrincipal principal, AtomicBoolean chainCalled)
            throws Exception {
        when(jwtService.parse("token")).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(1L)).thenReturn(principal);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.addHeader("Authorization", "Bearer token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> chainCalled.set(true));
        return response;
    }

    @Test
    void unverifiedUserIsBlockedWhenFlagIsOn() throws Exception {
        AtomicBoolean chainCalled = new AtomicBoolean();
        MockHttpServletResponse response = invoke(filter(true), "/api/bookings",
                new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 0), chainCalled);

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/auth/me", "/api/profile", "/api/auth/logout",
            "/api/auth/verify-email", "/api/auth/resend-verification"})
    void verificationRecoveryPathsStayReachable(String path) throws Exception {
        AtomicBoolean chainCalled = new AtomicBoolean();
        invoke(filter(true), path,
                new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 0), chainCalled);

        assertThat(chainCalled).isTrue();
    }

    @Test
    void adminBypassesEmailVerification() throws Exception {
        AtomicBoolean chainCalled = new AtomicBoolean();
        invoke(filter(true), "/api/admin/bookings",
                new AuthPrincipal(1L, "admin", "ROLE_ADMIN", 1, 0), chainCalled);

        assertThat(chainCalled).isTrue();
    }

    @Test
    void contextPathDoesNotBreakVerificationAllowlist() throws Exception {
        when(jwtService.parse("token")).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(1L))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 0));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ctx/api/auth/me");
        request.setServletPath("/api/auth/me");
        request.addHeader("Authorization", "Bearer token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter(true).doFilter(request, response, (req, res) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
    }

    @Test
    void flagOffDoesNotBlockUnverifiedUser() throws Exception {
        AtomicBoolean chainCalled = new AtomicBoolean();
        invoke(filter(false), "/api/bookings",
                new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 0), chainCalled);

        assertThat(chainCalled).isTrue();
    }
}
