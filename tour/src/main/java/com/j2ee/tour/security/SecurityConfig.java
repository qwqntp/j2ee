package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * Public, rate-limited auth endpoints that never use an existing session for authorization.
     * They are exempt from CSRF so a stale refresh cookie cannot block the force-relogin cutover.
     * Refresh, logout and change-password are deliberately NOT in this list.
     */
    private static final List<RequestMatcher> CSRF_EXEMPT_AUTH_POSTS = List.of(
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/login"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/register"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/google"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/forgot-password"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/reset-password"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/verify-email"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/email-change/verify"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/resend-verification"));

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RateLimitFilter rateLimitFilter;
    private final ObjectMapper objectMapper;
    private final boolean swaggerEnabled;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          RateLimitFilter rateLimitFilter,
                          ObjectMapper objectMapper,
                          @Value("${app.swagger.enabled:false}") boolean swaggerEnabled) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.objectMapper = objectMapper;
        this.swaggerEnabled = swaggerEnabled;
    }

    @Bean
    public HeaderCsrfTokenRepository csrfTokenRepository(
            @Value("${app.auth.cookie-secure:false}") boolean secure,
            @Value("${app.auth.cookie-same-site:Lax}") String sameSite,
            @Value("${app.auth.refresh-token-ttl:P7D}") Duration ttl) {
        return new HeaderCsrfTokenRepository(secure, sameSite, ttl);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   HeaderCsrfTokenRepository csrfTokenRepository)
            throws Exception {
        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        // The token is a plain UUID, not the XOR-encoded value the default
                        // handler expects. Read X-XSRF-TOKEN verbatim instead.
                        // Header-only: never accept the token from the _csrf request
                        // parameter (it can leak via URLs/logs); cookie clients must echo
                        // it in X-XSRF-TOKEN. Bearer-only requests skip CSRF entirely.
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler() {
                            @Override
                            public String resolveCsrfTokenValue(HttpServletRequest request,
                                                                CsrfToken token) {
                                return request.getHeader(token.getHeaderName());
                            }
                        })
                        // JWT authentication is reconstructed on every stateless request.
                        // AuthController rotates CSRF on login/refresh/password change; the
                        // default session strategy would otherwise delete it on every request.
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                        .requireCsrfProtectionMatcher(cookieCsrfMatcher()))
                .cors(Customizer.withDefaults())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                                        "Authentication required"))
                        .accessDeniedHandler((request, response, exception) ->
                                writeError(response, HttpServletResponse.SC_FORBIDDEN,
                                        "Access denied")))
                .authorizeHttpRequests(authorize -> {
                    authorize
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/auth/google",
                                "/api/auth/refresh",
                                "/api/auth/logout",
                                "/api/auth/forgot-password",
                                "/api/auth/reset-password",
                                "/api/auth/verify-email",
                                "/api/auth/email-change/verify",
                                "/api/auth/resend-verification")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/tours/**",
                                "/actuator/health", "/actuator/health/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/tours/**")
                        .permitAll()
                        // Exact path only: the controller itself validates the
                        // purpose=revalidate Bearer token and ROLE_ADMIN.
                        .requestMatchers(HttpMethod.GET, "/api/auth/revalidate-identity")
                        .permitAll();
                    authorize
                        .requestMatchers(HttpMethod.POST,
                                "/api/payments/callback/{bookingId:[0-9]+}").permitAll();
                    if (swaggerEnabled) {
                        authorize.requestMatchers(HttpMethod.GET,
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html").permitAll();
                    }
                    authorize
                        .requestMatchers(HttpMethod.GET,
                                "/api/payments/vnpay/ipn", "/api/payments/vnpay/ipn/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/payments/vnpay/status/*").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/api/invoices/me", "/api/invoices/me/by-booking/*").authenticated()
                        .requestMatchers(HttpMethod.POST,
                                "/api/bookings/*/payments/mock", "/api/bookings/*/payments/vnpay",
                                "/api/bookings/*/payments/vnpay/reconcile",
                                "/api/payments/vnpay/return").authenticated()
                        .requestMatchers("/error").permitAll()
                        // Staff is an explicit method/path allow-list, never an admin-prefix grant.
                        .requestMatchers(HttpMethod.GET,
                                "/api/admin/bookings",
                                "/api/admin/payments",
                                "/api/admin/customers", "/api/admin/customers/{id:[0-9]+}/bookings",
                                "/api/admin/departures", "/api/admin/departures/{id:[0-9]+}/passengers",
                                "/api/customers/{id:[0-9]+}",
                                "/api/payments", "/api/payments/{id:[0-9]+}",
                                "/api/bookings/{id:[0-9]+}/payments",
                                "/api/invoices", "/api/invoices/{id:[0-9]+}",
                                "/api/invoices/by-booking/{id:[0-9]+}")
                        .hasAnyRole("ADMIN", "STAFF")
                        .requestMatchers(HttpMethod.POST,
                                "/api/admin/payments/{id:[0-9]+}/reconcile")
                        .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/payments")
                        .hasAnyRole("ADMIN", "STAFF")
                        .requestMatchers(HttpMethod.POST, "/api/bookings")
                        .hasAnyRole("ADMIN", "USER")
                        .requestMatchers(HttpMethod.PUT, "/api/bookings/*")
                        .hasAnyRole("ADMIN", "USER")
                        .requestMatchers(HttpMethod.DELETE, "/api/bookings/*")
                        .hasAnyRole("ADMIN", "USER")
                        .requestMatchers(
                                "/api/admin/**",
                                "/api/accounts/**",
                                "/api/account-roles/**",
                                "/api/tour-departures/**",
                                "/api/promotions/**",
                                "/api/payments/**",
                                "/api/invoices/**",
                                "/api/customers/**",
                                "/api/travelers/**",
                                "/api/tour-guides/**",
                                "/api/tour-images/**",
                                "/api/accommodations/**",
                                "/api/travel-vehicles/**",
                                "/api/tourist-destinations/**",
                                "/api/bookings/*/payments/**")
                        .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/support/chat")
                        .hasRole("USER")
                        .requestMatchers(HttpMethod.POST, "/api/tours/*/ratings")
                        .hasAnyRole("ADMIN", "USER")
                        .anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(rateLimitFilter, JwtAuthenticationFilter.class);
        return http.build();
    }

    /**
     * Only unsafe methods that carry an auth cookie need CSRF protection, except the explicit
     * list of public auth POSTs above. Bearer clients keep working without it, and anonymous
     * unsafe requests are rejected by authorization.
     */
    private RequestMatcher cookieCsrfMatcher() {
        return request -> CsrfFilter.DEFAULT_CSRF_MATCHER.matches(request)
                && CSRF_EXEMPT_AUTH_POSTS.stream().noneMatch(matcher -> matcher.matches(request))
                && (hasCookie(request, AuthCookieService.ACCESS_COOKIE_NAME)
                    || hasCookie(request, AuthCookieService.COOKIE_NAME));
    }

    private boolean hasCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return true;
            }
        }
        return false;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") String allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-XSRF-TOKEN"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private void writeError(HttpServletResponse response, int status, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), ApiResponse.failure(message));
    }
}
