package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class JwtAuthenticationFilterTest {

    private final JwtService jwtService = mock(JwtService.class);
    private final CurrentAccountService currentAccountService = mock(CurrentAccountService.class);
    private final AuthCookieService authCookieService = mock(AuthCookieService.class);
    private final JwtAuthenticationFilter filter =
            new JwtAuthenticationFilter(jwtService, currentAccountService, authCookieService,
                    new ObjectMapper(), false);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void authenticatesRequestWithValidBearerToken() throws Exception {
        when(jwtService.parse("good-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        AuthPrincipal fromDb = new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1);
        when(currentAccountService.load(1L)).thenReturn(fromDb);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
        request.addHeader("Authorization", "Bearer good-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isEqualTo(fromDb);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting(authority -> authority.getAuthority())
                .containsExactly("ROLE_USER");
    }

    @Test
    void usesDatabaseRoleInsteadOfStaleTokenRole() throws Exception {
        when(jwtService.parse("stale-admin-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_ADMIN"));
        when(currentAccountService.load(1L))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/admin/bookings");
        request.addHeader("Authorization", "Bearer stale-admin-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isEqualTo(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1));
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting(authority -> authority.getAuthority())
                .containsExactly("ROLE_USER");
        verify(currentAccountService).load(1L);
    }

    @Test
    void rejectsAccountRefusedByDatabaseWithoutCallingTheChain() throws Exception {
        when(jwtService.parse("disabled-token"))
                .thenReturn(new AuthPrincipal(2L, "disabled", "ROLE_ADMIN"));
        when(currentAccountService.load(2L))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Account is disabled"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
        request.addHeader("Authorization", "Bearer disabled-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("Invalid or expired token");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void rejectsInvalidBearerTokenWithoutCallingTheChain() throws Exception {
        when(jwtService.parse("bad-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
        request.addHeader("Authorization", "Bearer bad-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("Invalid or expired token");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verifyNoInteractions(currentAccountService);
        verify(authCookieService, never()).clearAccess();
    }

    @Test
    void authenticatesRequestWithAccessCookieWhenNoBearerHeader() throws Exception {
        when(jwtService.parse("cookie-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        AuthPrincipal fromDb = new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1);
        when(currentAccountService.load(1L)).thenReturn(fromDb);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
        request.setCookies(new jakarta.servlet.http.Cookie("access_token", "cookie-token"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isEqualTo(fromDb);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting(authority -> authority.getAuthority())
                .containsExactly("ROLE_USER");
    }

    @Test
    void ignoresRequestsWithoutAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tours");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        verifyNoInteractions(currentAccountService);
    }

    @Test
    void staleAccessCookieOnPublicAuthEndpointClearsCookieAndContinuesChain() throws Exception {
        when(jwtService.parse("stale-cookie-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        when(authCookieService.clearAccess()).thenReturn(clearAccessCookie());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setCookies(new jakarta.servlet.http.Cookie("access_token", "stale-cookie-token"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        // The chain continues unauthenticated so POST /api/auth/login can recover.
        assertThat(chainCalled).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(authCookieService).clearAccess();
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(value -> value.contains("access_token=") && value.contains("Max-Age=0"));
    }

    @Test
    void staleAccessCookieOnPublicRefreshEndpointClearsCookieAndContinuesChain() throws Exception {
        when(jwtService.parse("stale-cookie-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        when(authCookieService.clearAccess()).thenReturn(clearAccessCookie());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/refresh");
        request.setCookies(new jakarta.servlet.http.Cookie("access_token", "stale-cookie-token"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        // The chain continues unauthenticated so POST /api/auth/refresh can recover via its cookie.
        assertThat(chainCalled).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(authCookieService).clearAccess();
    }

    @Test
    void staleAccessCookieOnProtectedEndpointContinuesUnauthenticated() throws Exception {
        when(jwtService.parse("stale-cookie-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        when(authCookieService.clearAccess()).thenReturn(clearAccessCookie());

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
        request.setCookies(new jakarta.servlet.http.Cookie("access_token", "stale-cookie-token"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        verify(authCookieService).clearAccess();
    }

    @Test
    void validAccessCookieStillAuthenticatesAndDoesNotClearTheCookie() throws Exception {
        when(jwtService.parse("cookie-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        AuthPrincipal fromDb = new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1);
        when(currentAccountService.load(1L)).thenReturn(fromDb);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
        request.setCookies(new jakarta.servlet.http.Cookie("access_token", "cookie-token"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        verify(authCookieService, never()).clearAccess();
    }

    @Test
    void getRevalidateIdentityBypassesAccessTokenParsing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/revalidate-identity");
        request.addHeader("Authorization", "Bearer rt-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        // Controller is the gate on this exact GET path; access parsing must not run.
        assertThat(chainCalled).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verifyNoInteractions(jwtService, currentAccountService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void nonGetRevalidateIdentityDoesNotBypass(String method) throws Exception {
        when(jwtService.parse("rt-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/auth/revalidate-identity");
        request.addHeader("Authorization", "Bearer rt-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        verify(jwtService).parse("rt-token");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/auth/revalidate-identity/", "/api/auth/Revalidate-Identity"})
    void revalidateIdentityPathVariantsDoNotBypass(String path) throws Exception {
        when(jwtService.parse("rt-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.addHeader("Authorization", "Bearer rt-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainCalled.set(true));

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        verify(jwtService).parse("rt-token");
    }

    private ResponseCookie clearAccessCookie() {
        return ResponseCookie.from("access_token", "")
                .httpOnly(true)
                .secure(false)
                .sameSite("Lax")
                .path("/api")
                .maxAge(Duration.ZERO)
                .build();
    }
}
