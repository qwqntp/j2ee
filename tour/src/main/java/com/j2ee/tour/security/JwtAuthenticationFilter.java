package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.ApiResponse;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    // Purpose-scoped identity check: permitAll in SecurityConfig, gated by AuthController
    // via JwtService.parseRevalidateToken. The access-token filter must not reject its
    // Bearer revalidate token (parse() correctly refuses that purpose) before it runs.
    private static final String REVALIDATE_IDENTITY_PATH = "/api/auth/revalidate-identity";
    private static final List<String> VERIFICATION_EXEMPT_PATHS = List.of(
            "/api/auth/me", "/api/profile", "/api/auth/logout",
            "/api/auth/verify-email", "/api/auth/resend-verification");

    private final JwtService jwtService;
    private final CurrentAccountService currentAccountService;
    private final AuthCookieService authCookieService;
    private final ObjectMapper objectMapper;
    private final boolean requireEmailVerification;

    public JwtAuthenticationFilter(JwtService jwtService,
                                   CurrentAccountService currentAccountService,
                                   AuthCookieService authCookieService,
                                   ObjectMapper objectMapper,
                                   @Value("${app.auth.require-email-verification:true}")
                                   boolean requireEmailVerification) {
        this.jwtService = jwtService;
        this.currentAccountService = currentAccountService;
        this.authCookieService = authCookieService;
        this.objectMapper = objectMapper;
        this.requireEmailVerification = requireEmailVerification;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestPath = request.getServletPath();
        if (requestPath == null || requestPath.isEmpty()) requestPath = request.getRequestURI();
        if ("GET".equals(request.getMethod()) && REVALIDATE_IDENTITY_PATH.equals(requestPath)) {
            filterChain.doFilter(request, response);
            return;
        }
        String token = accessToken(request);
        if (token == null) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            AuthPrincipal parsed = jwtService.parse(token);
            AuthPrincipal principal = currentAccountService.load(parsed.id());
            if (parsed.tokenVersion() != null
                    && !parsed.tokenVersion().equals(principal.tokenVersion())) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token");
            }
            String path = request.getServletPath();
            if (path == null || path.isEmpty()) path = request.getRequestURI();
            if (requireEmailVerification
                    && !"ROLE_ADMIN".equals(principal.role())
                    && !VERIFICATION_EXEMPT_PATHS.contains(path)
                    && !Integer.valueOf(1).equals(principal.emailVerified())) {
                SecurityContextHolder.clearContext();
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                objectMapper.writeValue(response.getWriter(),
                        ApiResponse.failure("Email not verified"));
                return;
            }
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(
                            principal,
                            null,
                            List.of(new SimpleGrantedAuthority(principal.role())));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (ApiException exception) {
            SecurityContextHolder.clearContext();
            if (accessTokenIsFromCookie(request)) {
                // The access token came from the HttpOnly cookie, so a stale value must not lock
                // the visitor out of auth recovery: clear it and continue unauthenticated. Public
                // auth endpoints (login, refresh, password recovery) then proceed normally, while
                // protected endpoints are denied by authorization. A stale Bearer credential keeps
                // the immediate 401 below.
                response.addHeader(HttpHeaders.SET_COOKIE, authCookieService.clearAccess().toString());
                filterChain.doFilter(request, response);
                return;
            }
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getWriter(),
                    ApiResponse.failure("Invalid or expired token"));
            return;
        }

        filterChain.doFilter(request, response);
    }

    /** A Bearer header wins; otherwise the HttpOnly access cookie is used. */
    private String accessToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String bearer = header.substring(BEARER_PREFIX.length());
            return bearer.isBlank() ? null : bearer;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (AuthCookieService.ACCESS_COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue() == null || cookie.getValue().isBlank()
                        ? null : cookie.getValue();
            }
        }
        return null;
    }

    /** True when the presented credential came from the access cookie, not a Bearer header. */
    private boolean accessTokenIsFromCookie(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            return false;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            if (AuthCookieService.ACCESS_COOKIE_NAME.equals(cookie.getName())) {
                return true;
            }
        }
        return false;
    }
}
