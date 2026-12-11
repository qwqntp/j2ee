package com.j2ee.tour.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.DefaultCsrfToken;

import java.time.Duration;
import java.util.UUID;

/**
 * Stateless CSRF repository for the cookie-authenticated browser client. The token is written
 * to a readable {@code XSRF-TOKEN} cookie (path {@code /api}) and echoed by the client in the
 * {@code X-XSRF-TOKEN} header; the same value is returned in {@code AuthResponse.csrfToken}.
 * Bearer clients are never challenged because CSRF only applies to requests carrying an auth
 * cookie (see SecurityConfig).
 */
public class HeaderCsrfTokenRepository implements CsrfTokenRepository {

    public static final String COOKIE_NAME = "XSRF-TOKEN";
    public static final String HEADER_NAME = "X-XSRF-TOKEN";
    private static final String PARAMETER_NAME = "_csrf";
    private static final String COOKIE_PATH = "/api";

    private final boolean secure;
    private final String sameSite;
    private final Duration ttl;

    public HeaderCsrfTokenRepository(boolean secure, String sameSite) {
        this(secure, sameSite, Duration.ofDays(7));
    }

    public HeaderCsrfTokenRepository(boolean secure, String sameSite, Duration ttl) {
        this.secure = secure;
        this.sameSite = sameSite;
        this.ttl = ttl;
    }

    @Override
    public CsrfToken generateToken(HttpServletRequest request) {
        return new DefaultCsrfToken(HEADER_NAME, PARAMETER_NAME, UUID.randomUUID().toString());
    }

    @Override
    public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
        ResponseCookie.ResponseCookieBuilder cookie = ResponseCookie
                .from(COOKIE_NAME, token == null ? "" : token.getToken())
                .httpOnly(false)
                .secure(secure)
                .sameSite(sameSite)
                .partitioned("None".equalsIgnoreCase(sameSite))
                .path(COOKIE_PATH)
                .maxAge(token == null ? Duration.ZERO : ttl);
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.build().toString());
    }

    @Override
    public CsrfToken loadToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                String value = cookie.getValue();
                if (value == null || value.isBlank()) {
                    return null;
                }
                return new DefaultCsrfToken(HEADER_NAME, PARAMETER_NAME, value);
            }
        }
        return null;
    }
}
