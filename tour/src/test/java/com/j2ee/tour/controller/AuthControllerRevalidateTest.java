package com.j2ee.tour.controller;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.security.AuthCookieService;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.security.JwtService;
import com.j2ee.tour.service.AuthService;
import com.j2ee.tour.service.GoogleAuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfTokenRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerRevalidateTest {

    @Mock
    private AuthService authService;
    @Mock
    private GoogleAuthService googleAuthService;
    @Mock
    private AuthCookieService cookieService;
    @Mock
    private CsrfTokenRepository csrfTokenRepository;
    @Mock
    private JwtService jwtService;

    private AuthController controller;

    @BeforeEach
    void setUp() {
        controller = new AuthController(authService, googleAuthService, cookieService,
                csrfTokenRepository, jwtService);
    }

    @Test
    void nonAdminPrincipalGetsForbidden() {
        var principal = new AuthPrincipal(2L, "user02", "ROLE_USER");

        assertThatThrownBy(() -> controller.revalidateToken(principal))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(jwtService, never()).issueRevalidateToken(principal);
    }

    @Test
    void missingPrincipalGetsForbidden() {
        assertThatThrownBy(() -> controller.revalidateToken(null))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void adminPrincipalGetsRevalidateToken() {
        var principal = new AuthPrincipal(1L, "admin", "ROLE_ADMIN");
        when(jwtService.issueRevalidateToken(principal)).thenReturn("revalidate-token");

        var response = controller.revalidateToken(principal);

        assertThat(response.data()).containsEntry("token", "revalidate-token");
    }
}
