package com.j2ee.tour.controller;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.dto.response.AccountResponse;
import com.j2ee.tour.security.AuthCookieService;
import com.j2ee.tour.security.CurrentAccountService;
import com.j2ee.tour.security.FixedWindowRateLimiter;
import com.j2ee.tour.security.HeaderCsrfTokenRepository;
import com.j2ee.tour.security.JwtService;
import com.j2ee.tour.service.AuthService;
import com.j2ee.tour.service.GoogleAuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Import(GlobalExceptionHandler.class)
class AuthControllerTest {

    private static final AccountResponse ACCOUNT =
            new AccountResponse(1L, "user01", "user01@example.com", 1, "ROLE_USER");
    private static final String CSRF_TOKEN_PATTERN = "[0-9a-f-]{36}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private GoogleAuthService googleAuthService;

    @MockitoBean
    private AuthCookieService cookieService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private CurrentAccountService currentAccountService;

    @MockitoBean
    private FixedWindowRateLimiter fixedWindowRateLimiter;

    @MockitoBean
    private CsrfTokenRepository csrfTokenRepository;

    // Delegate to the real repository so each call mints a fresh UUID and writes the
    // XSRF-TOKEN cookie, while still allowing verification of generateToken invocations.
    private final HeaderCsrfTokenRepository realCsrfRepository =
            new HeaderCsrfTokenRepository(false, "Lax");

    @BeforeEach
    void csrfTokenIsAvailable() {
        when(csrfTokenRepository.generateToken(any()))
                .thenAnswer(invocation -> realCsrfRepository.generateToken(
                        invocation.getArgument(0)));
        doAnswer(invocation -> {
            realCsrfRepository.saveToken(invocation.getArgument(0),
                    invocation.getArgument(1), invocation.getArgument(2));
            return null;
        }).when(csrfTokenRepository).saveToken(any(), any(), any());
    }

    @Test
    void loginReturnsAccessTokenAndSetsRefreshCookie() throws Exception {
        when(authService.login(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new AuthService.AuthResult("access-1", "refresh-1", ACCOUNT));
        when(cookieService.create("refresh-1")).thenReturn(cookie("refresh-1", Duration.ofDays(7)));
        when(cookieService.createAccess("access-1")).thenReturn(cookie("access_token", "access-1", Duration.ofMinutes(15)));

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"username\":\"user01\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.containsString("refresh_token=refresh-1")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.containsString("HttpOnly")))
                .andExpect(jsonPath("$.data.accessToken").value("access-1"))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("refresh_token=refresh-1"))))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("access_token=access-1"))))
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andReturn();

        String csrfToken = JsonPath.read(result.getResponse().getContentAsString(),
                "$.data.csrfToken");
        assertThat(csrfToken).matches(CSRF_TOKEN_PATTERN);
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(cookie -> cookie.contains("XSRF-TOKEN=" + csrfToken));
    }

    @Test
    void googleSignInReturnsAccessTokenAndSetsRefreshCookie() throws Exception {
        when(googleAuthService.signIn("google-id-token"))
                .thenReturn(new AuthService.AuthResult("access-google", "refresh-google", ACCOUNT));
        when(cookieService.create("refresh-google"))
                .thenReturn(cookie("refresh-google", Duration.ofDays(7)));
        when(cookieService.createAccess("access-google"))
                .thenReturn(cookie("access_token", "access-google", Duration.ofMinutes(15)));

        mockMvc.perform(post("/api/auth/google")
                        .contentType("application/json")
                        .content("{\"idToken\":\"google-id-token\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.containsString("refresh_token=refresh-google")))
                .andExpect(jsonPath("$.data.accessToken").value("access-google"));
    }

    @Test
    void googleSignInRequiresAnIdToken() throws Exception {
        mockMvc.perform(post("/api/auth/google")
                        .contentType("application/json")
                        .content("{\"idToken\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));
    }

    @Test
    void registerReturnsCreated() throws Exception {
        when(authService.register(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new AuthService.AuthResult("access-1", "refresh-1", ACCOUNT));
        when(cookieService.create("refresh-1")).thenReturn(cookie("refresh-1", Duration.ofDays(7)));
        when(cookieService.createAccess("access-1")).thenReturn(cookie("access_token", "access-1", Duration.ofMinutes(15)));

        mockMvc.perform(post("/api/auth/register")
                        .contentType("application/json")
                        .content("{\"username\":\"user01\",\"password\":\"password123\","
                                + "\"email\":\"user01@example.com\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.account.username").value("user01"));
    }

    @Test
    void registerWithoutSessionReturnsVerificationMessageAndNoAuthCookie() throws Exception {
        // Email verification is required: registration must not hand out a usable session.
        when(authService.register(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new AuthService.AuthResult(null, null, ACCOUNT));

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType("application/json")
                        .content("{\"username\":\"user01\",\"password\":\"password123\","
                                + "\"email\":\"user01@example.com\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Email verification sent"))
                .andExpect(jsonPath("$.data.account.username").value("user01"))
                .andReturn();

        Object accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.data.accessToken");
        assertThat(accessToken).isNull();
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        verify(cookieService, never()).create(org.mockito.ArgumentMatchers.any());
        verify(cookieService, never()).createAccess(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void refreshWithoutCookieReturnsUnauthorized() throws Exception {
        when(authService.refresh(null))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"));

        mockMvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid refresh token"));
    }

    @Test
    void refreshRotatesRefreshAndCsrfTokens() throws Exception {
        String presentedCsrf = "old-csrf-token";
        when(authService.refresh("old-refresh"))
                .thenReturn(new AuthService.AuthResult("access-2", "refresh-2", ACCOUNT));
        when(cookieService.create("refresh-2")).thenReturn(cookie("refresh-2", Duration.ofDays(7)));
        when(cookieService.createAccess("access-2")).thenReturn(cookie("access_token", "access-2", Duration.ofMinutes(15)));

        MvcResult result = mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new jakarta.servlet.http.Cookie(
                                AuthCookieService.COOKIE_NAME, "old-refresh"))
                        .cookie(new jakarta.servlet.http.Cookie(
                                HeaderCsrfTokenRepository.COOKIE_NAME, presentedCsrf)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.containsString("refresh_token=refresh-2")))
                .andExpect(jsonPath("$.data.accessToken").value("access-2"))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("refresh_token=refresh-2"))))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("access_token=access-2"))))
                .andReturn();

        String rotatedCsrf = JsonPath.read(result.getResponse().getContentAsString(),
                "$.data.csrfToken");
        assertThat(rotatedCsrf).matches(CSRF_TOKEN_PATTERN).isNotEqualTo(presentedCsrf);
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(cookie -> cookie.contains("XSRF-TOKEN=" + rotatedCsrf))
                .noneMatch(cookie -> cookie.contains("XSRF-TOKEN=" + presentedCsrf));
        verify(csrfTokenRepository).generateToken(any());
    }

    @Test
    void forgotPasswordReturnsGenericMessage() throws Exception {
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType("application/json")
                        .content("{\"email\":\"user01@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message")
                        .value("If the email exists, a password reset link has been sent"));
    }

    @Test
    void resetPasswordReturnsOk() throws Exception {
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType("application/json")
                        .content("{\"token\":\"reset-token\",\"newPassword\":\"new-password\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password reset"));
    }

    @Test
    void verifyEmailReturnsOk() throws Exception {
        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType("application/json")
                        .content("{\"token\":\"verify-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Email verified"));
    }

    @Test
    void logoutClearsCookie() throws Exception {
        when(cookieService.clear()).thenReturn(cookie("", Duration.ZERO));
        when(cookieService.clearAccess()).thenReturn(cookie("access_token", "", Duration.ZERO));

        mockMvc.perform(post("/api/auth/logout").cookie(new jakarta.servlet.http.Cookie(
                        AuthCookieService.COOKIE_NAME, "refresh-1")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.containsString("Max-Age=0")));
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return cookie(AuthCookieService.COOKIE_NAME, value, maxAge);
    }

    private ResponseCookie cookie(String name, String value, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(false)
                .sameSite("Lax")
                .path("/api/auth")
                .maxAge(maxAge)
                .build();
    }
}
