package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.ApiResponse;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final CurrentAccountService currentAccountService;
    private final AuthCookieService authCookieService;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = accessToken(request);
        if (token == null) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            AuthPrincipal parsed = jwtService.parse(token);
            AuthPrincipal principal = currentAccountService.load(parsed.id());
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
