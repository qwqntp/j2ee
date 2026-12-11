package com.j2ee.tour.security;

import tools.jackson.databind.ObjectMapper;
import com.j2ee.tour.common.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final RequestMatcher BOOKING_PAYMENT_POST =
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/bookings/*/payments/**");

    private final FixedWindowRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final boolean trustProxy;

    public RateLimitFilter(FixedWindowRateLimiter rateLimiter,
                           ObjectMapper objectMapper,
                           @Value("${app.security.trust-proxy:false}") boolean trustProxy) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.trustProxy = trustProxy;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String bucket = "POST".equals(request.getMethod()) ? bucketFor(request) : null;
        if (bucket != null) {
            int limit = switch (bucket) {
                case "refresh" -> 30;
                case "forgot-password", "resend-verification", "email-change-attempt",
                        "email-change-mail", "email-change-verify" -> 5;
                case "vnpay-return" -> 30;
                case "support-chat" -> 20;
                default -> 10;
            };
            long retryAfter = rateLimiter.acquire(clientIp(request) + "|" + bucket, limit);
            if (retryAfter > 0) {
                response.setStatus(429);
                response.setHeader("Retry-After", Long.toString(retryAfter));
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                objectMapper.writeValue(response.getWriter(),
                        ApiResponse.failure("Too many requests"));
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private String bucketFor(HttpServletRequest request) {
        return switch (request.getRequestURI()) {
            case "/api/auth/login", "/api/auth/register" -> "credentials";
            case "/api/auth/google" -> "google";
            case "/api/auth/refresh" -> "refresh";
            case "/api/auth/change-password" -> "change-password";
            case "/api/auth/forgot-password" -> "forgot-password";
            case "/api/auth/reset-password" -> "reset-password";
            case "/api/auth/resend-verification" -> "resend-verification";
            case "/api/auth/email-change" -> "email-change-attempt";
            case "/api/auth/email-change/reauth", "/api/auth/email-change/resend" -> "email-change-mail";
            case "/api/auth/email-change/verify" -> "email-change-verify";
            case "/api/bookings" -> "bookings";
            case "/api/payments" -> "payments";
            case "/api/payments/vnpay/return" -> "vnpay-return";
            case "/api/support/chat" -> "support-chat";
            // Mock, signed callback, VNPay create and reconcile share one payment-attempt bucket.
            default -> BOOKING_PAYMENT_POST.matches(request) ? "vnpay" : null;
        };
    }

    private String clientIp(HttpServletRequest request) {
        if (!trustProxy) {
            return request.getRemoteAddr();
        }
        String header = request.getHeader("X-Forwarded-For");
        if (header == null || header.isBlank()) {
            return request.getRemoteAddr();
        }
        // Single trusted proxy: the rightmost hop is the one our proxy appended.
        String[] hops = header.split(",");
        return hops[hops.length - 1].trim();
    }
}
