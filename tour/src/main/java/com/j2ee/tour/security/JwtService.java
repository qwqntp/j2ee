package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey key;
    private final Clock clock;
    private final Duration accessTokenTtl;

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.access-token-ttl:PT15M}") Duration accessTokenTtl,
                      Clock clock) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.accessTokenTtl = accessTokenTtl;
        this.clock = clock;
    }

    public String issue(Long accountId, String username, String role) {
        return issue(accountId, username, role, 0);
    }

    public String issue(Long accountId, String username, String role, Integer tokenVersion) {
        Instant now = clock.instant();
        return Jwts.builder()
                .subject(accountId.toString())
                .claim("username", username)
                .claim("role", role)
                .claim("tokenVersion", tokenVersion == null ? 0 : tokenVersion)
                .claim("purpose", "access")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTokenTtl)))
                .signWith(key)
                .compact();
    }

    public String issueRevalidateToken(AuthPrincipal principal) {
        Instant now = clock.instant();
        return Jwts.builder()
                .subject(principal.id().toString())
                .claim("username", principal.username())
                .claim("role", principal.role())
                .claim("tokenVersion", principal.tokenVersion())
                .claim("purpose", "revalidate")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(5))))
                .signWith(key)
                .compact();
    }


    /** Purpose-scoped parsing for the frontend revalidate route ONLY: the token must carry
     *  purpose=revalidate. This never authenticates normal backend APIs (see {@link #parse}). */
    public AuthPrincipal parseRevalidateToken(String token) {
        try {
            Claims claims = verifiedClaims(token);
            if (!"revalidate".equals(claims.get("purpose", String.class))) {
                throw new IllegalArgumentException("Wrong token purpose");
            }
            return principalFrom(claims);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }
    }

    public AuthPrincipal parse(String token) {
        try {
            Claims claims = verifiedClaims(token);
            String purpose = claims.get("purpose", String.class);
            // parse() is access-token parsing: a token minted for another purpose (e.g. the
            // 5-minute revalidate token for the frontend revalidate route) must never
            // authenticate backend APIs. Legacy access tokens carry no purpose claim.
            if (purpose != null && !"access".equals(purpose)) {
                throw new IllegalArgumentException("Wrong token purpose");
            }
            return principalFrom(claims);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }
    }

    private Claims verifiedClaims(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }
    }

    private AuthPrincipal principalFrom(Claims claims) {
        String role = claims.get("role", String.class);
        String username = claims.get("username", String.class);
        Integer tokenVersion = claims.get("tokenVersion", Integer.class);
        if (role == null || username == null) {
            throw new IllegalArgumentException("Missing token claims");
        }
        return new AuthPrincipal(Long.valueOf(claims.getSubject()), username, role,
                1, 1, tokenVersion == null ? 0 : tokenVersion);
    }
}
