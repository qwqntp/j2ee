package com.j2ee.tour.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class AuthCookieService {

    public static final String COOKIE_NAME = "refresh_token";
    public static final String ACCESS_COOKIE_NAME = "access_token";
    private static final String COOKIE_PATH = "/api/auth";
    private static final String ACCESS_COOKIE_PATH = "/api";

    private final boolean secure;
    private final String sameSite;
    private final Duration ttl;
    private final Duration accessTtl;

    public AuthCookieService(@Value("${app.auth.cookie-secure:false}") boolean secure,
                             @Value("${app.auth.cookie-same-site:Lax}") String sameSite,
                             @Value("${app.auth.refresh-token-ttl:P7D}") Duration ttl,
                             @Value("${app.jwt.access-token-ttl:PT15M}") Duration accessTtl,
                             Environment environment) {
        if (!secure && environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException(
                    "app.auth.cookie-secure must be true when the prod profile is active");
        }
        if ("none".equalsIgnoreCase(sameSite) && !secure) {
            throw new IllegalStateException(
                    "app.auth.cookie-same-site=None requires app.auth.cookie-secure=true");
        }
        this.secure = secure;
        this.sameSite = sameSite == null ? "Lax" : sameSite;
        this.ttl = ttl;
        this.accessTtl = accessTtl;
    }

    public ResponseCookie create(String refreshToken) {
        return base(COOKIE_NAME, refreshToken, COOKIE_PATH).maxAge(ttl).build();
    }

    public ResponseCookie clear() {
        return base(COOKIE_NAME, "", COOKIE_PATH).maxAge(Duration.ZERO).build();
    }

    public ResponseCookie createAccess(String accessToken) {
        return base(ACCESS_COOKIE_NAME, accessToken, ACCESS_COOKIE_PATH).maxAge(accessTtl).build();
    }

    public ResponseCookie clearAccess() {
        return base(ACCESS_COOKIE_NAME, "", ACCESS_COOKIE_PATH).maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String name, String value, String path) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                // Cross-site contexts (e.g. Vercel frontend -> Heroku API) reject
                // SameSite=None cookies unless they are also Partitioned.
                .partitioned("None".equalsIgnoreCase(sameSite))
                .path(path);
    }
}
