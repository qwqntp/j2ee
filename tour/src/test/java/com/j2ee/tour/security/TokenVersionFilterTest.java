package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TokenVersionFilterTest {
    private final JwtService jwtService = mock(JwtService.class);
    private final CurrentAccountService currentAccountService = mock(CurrentAccountService.class);
    private final AuthCookieService authCookieService = mock(AuthCookieService.class);
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(
            jwtService, currentAccountService, authCookieService, new ObjectMapper(), false);

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    @Test
    void oldBearerTokenFailsAfterVersionIncrement() throws Exception {
        when(jwtService.parse("old-token")).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1, 2));
        when(currentAccountService.load(1L))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1, 3));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
        request.addHeader("Authorization", "Bearer old-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> chainCalled.set(true));

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
