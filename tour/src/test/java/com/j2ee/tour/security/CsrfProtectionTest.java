package com.j2ee.tour.security;

import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.controller.AuthController;
import com.j2ee.tour.controller.BookingController;
import com.j2ee.tour.controller.ProfileController;
import com.j2ee.tour.controller.AccountController;
import com.j2ee.tour.dto.response.AccountResponse;
import com.j2ee.tour.dto.response.BookingResponse;
import com.j2ee.tour.service.AuthService;
import com.j2ee.tour.service.BookingService;
import com.j2ee.tour.service.GoogleAuthService;
import com.j2ee.tour.service.ProfileService;
import com.j2ee.tour.service.AccountService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthController.class, BookingController.class, ProfileController.class, AccountController.class})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class CsrfProtectionTest {

    private static final String ACCESS_COOKIE = "access_token";
    private static final String REFRESH_COOKIE = "refresh_token";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";
    private static final String BOOKING_BODY =
            "{\"departureId\":1,\"guestCount\":1}";

    private static final AccountResponse ACCOUNT =
            new AccountResponse(1L, "user01", "user01@example.com", 1, "ROLE_USER");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private GoogleAuthService googleAuthService;

    @MockitoBean
    private AuthCookieService cookieService;

    @MockitoBean
    private BookingService bookingService;

    @MockitoBean
    private ProfileService profileService;

    @MockitoBean
    private AccountService accountService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private CurrentAccountService currentAccountService;

    @MockitoBean
    private FixedWindowRateLimiter fixedWindowRateLimiter;

    @BeforeEach
    void stubSuccessfulWrites() {
        when(cookieService.create(any())).thenReturn(ResponseCookie
                .from(REFRESH_COOKIE, "refresh-1").httpOnly(true).path("/api/auth").build());
        when(bookingService.create(any(), any())).thenReturn(new BookingResponse(
                1L, "BK-1", 1L, null, 1L, null, 1,
                new BigDecimal("100.00"), new BigDecimal("100.00"), BigDecimal.ZERO,
                new BigDecimal("100.00"), "PENDING", null, List.of(), null));
    }

    @Test
    void loginReturnsCsrfTokenMatchingTheSetCookie() throws Exception {
        when(authService.login(any()))
                .thenReturn(new AuthService.AuthResult("access-1", "refresh-1", ACCOUNT));
        when(cookieService.createAccess("access-1")).thenReturn(ResponseCookie
                .from("access_token", "access-1").httpOnly(true).path("/api").build());

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"username\":\"user01\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String csrfToken = JsonPath.read(result.getResponse().getContentAsString(),
                "$.data.csrfToken");
        assertThat(csrfToken).matches("[0-9a-f-]{36}");
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(cookie -> cookie.contains("XSRF-TOKEN=" + csrfToken))
                .anyMatch(cookie -> cookie.contains("Path=/api"));
    }

    @Test
    void loginWithStaleRefreshCookieNeedsNoCsrfHeader() throws Exception {
        when(authService.login(any()))
                .thenReturn(new AuthService.AuthResult("access-1", "refresh-1", ACCOUNT));
        when(cookieService.createAccess("access-1")).thenReturn(ResponseCookie
                .from(ACCESS_COOKIE, "access-1").httpOnly(true).path("/api").build());

        mockMvc.perform(post("/api/auth/login")
                        .cookie(new Cookie(REFRESH_COOKIE, "old-refresh"))
                        .contentType("application/json")
                        .content("{\"username\":\"user01\",\"password\":\"password123\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void sessionDependentAuthPostsStayCsrfProtected() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .cookie(new Cookie(REFRESH_COOKIE, "old-refresh")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/auth/change-password")
                        .cookie(new Cookie(ACCESS_COOKIE, "access-1"))
                        .contentType("application/json")
                        .content("{\"currentPassword\":\"old\",\"newPassword\":\"new\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void postWithAccessCookieAndNoCsrfHeaderIsForbidden() throws Exception {
        mockMvc.perform(post("/api/bookings")
                        .cookie(new Cookie(ACCESS_COOKIE, "access-1"))
                        .cookie(new Cookie(CSRF_COOKIE, "csrf-1"))
                        .contentType("application/json")
                        .content(BOOKING_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void postWithAccessCookieAndWrongCsrfHeaderIsForbidden() throws Exception {
        mockMvc.perform(post("/api/bookings")
                        .cookie(new Cookie(ACCESS_COOKIE, "access-1"))
                        .cookie(new Cookie(CSRF_COOKIE, "csrf-1"))
                        .header(CSRF_HEADER, "wrong-token")
                        .contentType("application/json")
                        .content(BOOKING_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void postWithAccessCookieAndMatchingCsrfHeaderSucceeds() throws Exception {
        when(jwtService.parse("access-1"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(1L))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1));

        mockMvc.perform(post("/api/bookings")
                        .cookie(new Cookie(ACCESS_COOKIE, "access-1"))
                        .cookie(new Cookie(CSRF_COOKIE, "csrf-1"))
                        .header(CSRF_HEADER, "csrf-1")
                        .contentType("application/json")
                        .content(BOOKING_BODY))
                .andExpect(status().isCreated());
    }

    @Test
    void postWithBearerTokenNeedsNoCsrfHeader() throws Exception {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(1L))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1));

        mockMvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer user-token")
                        .contentType("application/json")
                        .content(BOOKING_BODY))
                .andExpect(status().isCreated());
    }

    @Test
    void refreshWithOnlyRefreshCookieNeedsCsrfHeader() throws Exception {
        when(authService.refresh("old-refresh"))
                .thenReturn(new AuthService.AuthResult("access-2", "refresh-2", ACCOUNT));

        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new Cookie(REFRESH_COOKIE, "old-refresh")))
                .andExpect(status().isForbidden());
    }

    @Test
    void freshLoginCookiesAuthorizeProfileAccountAndPasswordMutations() throws Exception {
        AccountResponse admin = new AccountResponse(1L, "admin", "admin@example.test", 1, "ROLE_ADMIN");
        when(authService.login(any())).thenReturn(new AuthService.AuthResult("access-1", "refresh-1", admin));
        when(authService.changePassword(eq(1L), any()))
                .thenReturn(new AuthService.AuthResult("access-1", "refresh-1", admin));
        when(cookieService.createAccess("access-1")).thenReturn(ResponseCookie
                .from(ACCESS_COOKIE, "access-1").httpOnly(true).path("/api").build());
        when(jwtService.parse("access-1")).thenReturn(new AuthPrincipal(1L, "admin", "ROLE_ADMIN"));
        when(currentAccountService.load(1L)).thenReturn(new AuthPrincipal(1L, "admin", "ROLE_ADMIN", 1, 1));

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"username\":\"admin\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn();
        String token = JsonPath.read(login.getResponse().getContentAsString(), "$.data.csrfToken");
        assertThat(login.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(cookie -> cookie.contains("XSRF-TOKEN=" + token) && cookie.contains("Path=/api"));
        Cookie access = new Cookie(ACCESS_COOKIE, "access-1");
        Cookie csrf = new Cookie(CSRF_COOKIE, token);

        mockMvc.perform(put("/api/profile").cookie(access, csrf).header(CSRF_HEADER, token)
                        .contentType("application/json").content("{\"name\":\"Admin\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/accounts/771").cookie(access, csrf).header(CSRF_HEADER, token)
                        .contentType("application/json")
                        .content("{\"username\":\"sample\",\"emailVerified\":1,\"status\":1,\"roleId\":1}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/change-password").cookie(access, csrf).header(CSRF_HEADER, token)
                        .contentType("application/json")
                        .content("{\"currentPassword\":\"oldpassword\",\"newPassword\":\"newpassword\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void accessCookieAndHeaderWithoutCsrfCookieIsForbidden() throws Exception {
        mockMvc.perform(put("/api/profile")
                        .cookie(new Cookie(ACCESS_COOKIE, "access-1"))
                        .header(CSRF_HEADER, "any-token")
                        .contentType("application/json").content("{\"name\":\"Admin\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticatedSessionCheckDoesNotDeleteCsrfCookie() throws Exception {
        when(jwtService.parse("access-1")).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(1L)).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1));
        when(authService.me(1L)).thenReturn(ACCOUNT);
        MvcResult result = mockMvc.perform(get("/api/auth/me")
                        .cookie(new Cookie(ACCESS_COOKIE, "access-1"), new Cookie(CSRF_COOKIE, "csrf-1")))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .noneMatch(cookie -> cookie.startsWith(CSRF_COOKIE + "=") && cookie.contains("Max-Age=0"));
    }

    @Test
    void refreshRotatesCsrfAndRequiresTheNewCookieAndHeaderForMutation() throws Exception {
        when(authService.refresh("refresh-1"))
                .thenReturn(new AuthService.AuthResult("access-1", "refresh-1", ACCOUNT));
        when(cookieService.createAccess("access-1")).thenReturn(ResponseCookie
                .from(ACCESS_COOKIE, "access-1").httpOnly(true).path("/api").build());
        when(jwtService.parse("access-1")).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(1L)).thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1));

        MvcResult refresh = mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new Cookie(REFRESH_COOKIE, "refresh-1"), new Cookie(CSRF_COOKIE, "old-csrf"))
                        .header(CSRF_HEADER, "old-csrf"))
                .andExpect(status().isOk()).andReturn();
        String rotated = JsonPath.read(refresh.getResponse().getContentAsString(), "$.data.csrfToken");
        assertThat(rotated).isNotEqualTo("old-csrf");
        assertThat(refresh.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(cookie -> cookie.contains("XSRF-TOKEN=" + rotated) && cookie.contains("Path=/api"));
        mockMvc.perform(put("/api/profile")
                        .cookie(new Cookie(ACCESS_COOKIE, "access-1"), new Cookie(CSRF_COOKIE, rotated))
                        .header(CSRF_HEADER, "old-csrf")
                        .contentType("application/json").content("{\"name\":\"User\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/profile")
                        .cookie(new Cookie(ACCESS_COOKIE, "access-1"), new Cookie(CSRF_COOKIE, rotated))
                        .header(CSRF_HEADER, rotated)
                        .contentType("application/json").content("{\"name\":\"User\"}"))
                .andExpect(status().isOk());
    }
}
