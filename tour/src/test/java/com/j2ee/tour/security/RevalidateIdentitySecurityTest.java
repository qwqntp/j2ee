package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.controller.AuthController;
import com.j2ee.tour.dto.response.AccountResponse;
import com.j2ee.tour.service.AuthService;
import com.j2ee.tour.service.GoogleAuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Purpose-scoped revalidate identity: GET /api/auth/revalidate-identity accepts only
// purpose=revalidate tokens (admin), while /api/auth/me and normal APIs still reject them.
@WebMvcTest(controllers = AuthController.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class RevalidateIdentitySecurityTest {

    private static final Instant NOW = Instant.parse("2026-10-26T00:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private GoogleAuthService googleAuthService;

    @MockitoBean
    private AuthCookieService authCookieService;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private CurrentAccountService currentAccountService;

    @MockitoBean
    private FixedWindowRateLimiter limiter;

    private JwtService realJwtAt(Instant instant) {
        return new JwtService("01234567890123456789012345678901",
                Duration.ofMinutes(15), Clock.fixed(instant, ZoneId.of("UTC")));
    }

    @Test
    void parseRevalidateTokenAcceptsOnlyRevalidatePurpose() {
        JwtService real = realJwtAt(NOW);
        String revalidate = real.issueRevalidateToken(new AuthPrincipal(7L, "admin", "ROLE_ADMIN", 1, 1, 3));

        assertThat(real.parseRevalidateToken(revalidate).role()).isEqualTo("ROLE_ADMIN");
        assertThatThrownBy(() -> real.parseRevalidateToken(real.issue(7L, "admin", "ROLE_ADMIN")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> realJwtAt(NOW.plus(Duration.ofMinutes(6))).parseRevalidateToken(revalidate))
                .isInstanceOf(ApiException.class);
        // SEC-01 intact: the same token is still not an access token.
        assertThatThrownBy(() -> real.parse(revalidate)).isInstanceOf(ApiException.class);
    }

    @Test
    void revalidateIdentityReturnsRoleOnlyForAdminRevalidateToken() throws Exception {
        when(jwt.parseRevalidateToken("rt-token"))
                .thenReturn(new AuthPrincipal(7L, "admin", "ROLE_ADMIN", 1, 1, 3));

        mvc.perform(get("/api/auth/revalidate-identity").header("Authorization", "Bearer rt-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roleName").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.data.username").doesNotExist())
                .andExpect(jsonPath("$.data.id").doesNotExist())
                .andExpect(jsonPath("$.data.email").doesNotExist());
        // Bearer revalidate token must bypass access-token parsing entirely on this path.
        verify(jwt, never()).parse(anyString());
    }

    @Test
    void revalidateIdentityRejectsMissingWrongPurposeAndInvalidTokens() throws Exception {
        mvc.perform(get("/api/auth/revalidate-identity"))
                .andExpect(status().isUnauthorized());

        when(jwt.parseRevalidateToken("access-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        mvc.perform(get("/api/auth/revalidate-identity").header("Authorization", "Bearer access-token"))
                .andExpect(status().isUnauthorized());

        when(jwt.parseRevalidateToken("bad-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        mvc.perform(get("/api/auth/revalidate-identity").header("Authorization", "Bearer bad-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void revalidateIdentityRejectsNonAdminRevalidateToken() throws Exception {
        when(jwt.parseRevalidateToken("user-rt-token"))
                .thenReturn(new AuthPrincipal(8L, "user01", "ROLE_USER", 1, 1, 0));

        mvc.perform(get("/api/auth/revalidate-identity").header("Authorization", "Bearer user-rt-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonGetAndPathVariantsDoNotBypassToController() throws Exception {
        // Even a stubbed valid revalidate principal must not reach the controller:
        // the filter bypass is GET + exact path only, everything else is access-parsed.
        when(jwt.parseRevalidateToken("rt-token"))
                .thenReturn(new AuthPrincipal(7L, "admin", "ROLE_ADMIN", 1, 1, 3));
        when(jwt.parse("rt-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));

        mvc.perform(post("/api/auth/revalidate-identity").header("Authorization", "Bearer rt-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/revalidate-identity/").header("Authorization", "Bearer rt-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/Revalidate-Identity").header("Authorization", "Bearer rt-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/revalidate-identity"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void revalidateTokenStillRejectedOnMeAndNormalAccessTokenStillWorks() throws Exception {
        when(jwt.parse("rt-token"))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer rt-token"))
                .andExpect(status().isUnauthorized());

        when(jwt.parse("access-token")).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(1L)).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1));
        when(authService.me(1L))
                .thenReturn(new AccountResponse(1L, "user01", "user01@example.com", 1, "ROLE_USER"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer access-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("user01"));
    }
}
