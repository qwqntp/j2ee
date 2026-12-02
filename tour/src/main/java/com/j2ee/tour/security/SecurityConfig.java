package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiResponse;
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
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RateLimitFilter rateLimitFilter;
    private final ObjectMapper objectMapper;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          RateLimitFilter rateLimitFilter,
                          ObjectMapper objectMapper) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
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
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/auth/google",
                                "/api/auth/refresh",
                                "/api/auth/logout",
                                "/api/auth/forgot-password",
                                "/api/auth/reset-password",
                                "/api/auth/verify-email")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/tours/**",
                                "/actuator/health",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/payments/vnpay/ipn", "/api/payments/vnpay/ipn/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/payments/vnpay/status/*").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/invoices/me").authenticated()
                        // Owner-scoped by-booking invoice read: any authenticated account may
                        // reach the service; non-admin/non-staff callers are restricted there.
                        .requestMatchers(HttpMethod.GET, "/api/invoices/by-booking/{id:[0-9]+}")
                        .authenticated()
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
                                "/api/invoices", "/api/invoices/{id:[0-9]+}")
                        .hasAnyRole("ADMIN", "STAFF")
                        .requestMatchers(HttpMethod.POST,
                                "/api/admin/payments/{id:[0-9]+}/reconcile", "/api/payments")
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
                                "/api/refunds/**",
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
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(rateLimitFilter, JwtAuthenticationFilter.class);
        return http.build();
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
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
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
