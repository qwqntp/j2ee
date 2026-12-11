package com.j2ee.tour.controller;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.ApiResponse;
import com.j2ee.tour.common.OpenApiConfig;
import com.j2ee.tour.dto.request.ChangePasswordRequest;
import com.j2ee.tour.dto.request.ForgotPasswordRequest;
import com.j2ee.tour.dto.request.GoogleLoginRequest;
import com.j2ee.tour.dto.request.LoginRequest;
import com.j2ee.tour.dto.request.RegisterRequest;
import com.j2ee.tour.dto.request.ResetPasswordRequest;
import com.j2ee.tour.dto.request.VerifyEmailRequest;
import com.j2ee.tour.dto.response.AccountResponse;
import com.j2ee.tour.dto.response.AuthResponse;
import com.j2ee.tour.security.AuthCookieService;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.security.JwtService;
import com.j2ee.tour.service.AuthService;
import com.j2ee.tour.service.GoogleAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.CookieValue;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Auth", description = "Registration, login, refresh, logout")
public class AuthController {

    private final AuthService authService;
    private final GoogleAuthService googleAuthService;
    private final AuthCookieService cookieService;
    private final CsrfTokenRepository csrfTokenRepository;
    private final JwtService jwtService;

    @PostMapping("/register")
    @Operation(summary = "Register a new account",
            description = "Creates an account and sends an email verification link. While email "
                    + "verification is required no session is issued (no tokens or cookies are set); "
                    + "the client should land on the verification flow. Rate limit: 10 requests per minute per IP, shared with login.")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        return withCookie(authService.register(request), HttpStatus.CREATED,
                servletRequest, servletResponse);
    }

    @PostMapping("/login")
    @Operation(summary = "Log in and receive an access token",
            description = "Returns a 15-minute access token and sets the HttpOnly refresh_token cookie. "
                    + "Unverified accounts are rejected with 403 when email verification is required. "
                    + "Rate limit: 10 requests per minute per IP, shared with register.")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        return withCookie(authService.login(request), HttpStatus.OK,
                servletRequest, servletResponse);
    }

    @PostMapping("/google")
    @Operation(summary = "Sign in with a Google Identity Services ID token",
            description = "Verifies the Google ID token (signature, issuer, audience, expiry and "
                    + "email_verified) and returns the same access token + refresh cookie as login. "
                    + "Creates an account or links Google to an existing email account. "
                    + "Rate limit: 10 requests per minute per IP.")
    public ResponseEntity<ApiResponse<AuthResponse>> google(
            @Valid @RequestBody GoogleLoginRequest request,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        return withCookie(googleAuthService.signIn(request.idToken()), HttpStatus.OK,
                servletRequest, servletResponse);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate the refresh token and issue a new access token",
            description = "Reads the refresh_token cookie, revokes it and sets a new one. Reusing a revoked token revokes every token for the account. Rate limit: 30 requests per minute per IP.")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(
            @CookieValue(name = AuthCookieService.COOKIE_NAME, required = false) String refreshToken,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        return withCookie(authService.refresh(refreshToken), HttpStatus.OK,
                servletRequest, servletResponse);
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke the presented refresh token",
            description = "Idempotent. Revokes the cookie token when present and always clears the cookie.")
    public ResponseEntity<ApiResponse<Void>> logout(
            @CookieValue(name = AuthCookieService.COOKIE_NAME, required = false) String refreshToken,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        authService.logout(refreshToken);
        csrfTokenRepository.saveToken(null, servletRequest, servletResponse);
        servletResponse.addHeader(HttpHeaders.SET_COOKIE, cookieService.clear().toString());
        servletResponse.addHeader(HttpHeaders.SET_COOKIE, cookieService.clearAccess().toString());
        return ResponseEntity.ok()
                .body(ApiResponse.<Void>success("Logged out", null));
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Request a password reset link",
            description = "Always returns the same message so account existence is not revealed. "
                    + "The reset token is stored hashed and expires after 30 minutes.")
    public ApiResponse<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request.email());
        return ApiResponse.success(
                "If the email exists, a password reset link has been sent", null);
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Reset a password with a one-time token",
            description = "Consumes the reset token, changes the password, and revokes all refresh tokens.")
    public ApiResponse<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ApiResponse.success("Password reset", null);
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change the current account password",
            description = "Requires a Bearer access token. Revokes every refresh token, sets a new "
                    + "refresh cookie, and returns a new access token. Already-issued access tokens are "
                    + "rejected immediately. Rate limit: 10 requests per minute per IP.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    public ResponseEntity<ApiResponse<AuthResponse>> changePassword(
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        return withCookie(authService.changePassword(principal.id(), request), HttpStatus.OK,
                servletRequest, servletResponse);
    }

    @PostMapping("/verify-email")
    @Operation(summary = "Verify an email address with a one-time token",
            description = "Consumes the verification token and marks the account email as verified.")
    public ApiResponse<Void> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        authService.verifyEmail(request);
        return ApiResponse.success("Email verified", null);
    }

    @PostMapping("/resend-verification")
    @Operation(summary = "Resend an email verification link",
            description = "Always returns the same message so account existence is not revealed. "
                    + "Only unverified accounts receive a fresh link. Rate limit: 5 requests per minute per IP.")
    public ApiResponse<Void> resendVerification(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.resendVerification(request.email());
        return ApiResponse.success(
                "If the email exists, a verification link has been sent", null);
    }

    @PostMapping("/revalidate-token")
    @Operation(summary = "Mint a short-lived cache revalidation token",
            description = "Admins only. The token is presented to the frontend revalidate route, "
                    + "which cannot read the cross-site auth cookies itself.")
    public ApiResponse<Map<String, String>> revalidateToken(
            @AuthenticationPrincipal AuthPrincipal principal) {
        if (principal == null || !"ROLE_ADMIN".equals(principal.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin only");
        }
        return ApiResponse.success(Map.of("token", jwtService.issueRevalidateToken(principal)));
    }

    @GetMapping("/revalidate-identity")
    @Operation(summary = "Purpose-scoped identity check for the frontend revalidate route",
            description = "Requires a Bearer revalidate token (purpose=revalidate, ROLE_ADMIN). "
                    + "Returns only the role name, never an account profile. Access tokens are rejected; "
                    + "this endpoint is permitAll at the filter-chain level and the controller is the gate.")
    public ApiResponse<Map<String, String>> revalidateIdentity(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }
        String token = authorization.substring("Bearer ".length()).trim();
        if (token.isEmpty()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }
        AuthPrincipal principal = jwtService.parseRevalidateToken(token);
        if (!"ROLE_ADMIN".equals(principal.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin only");
        }
        return ApiResponse.success(Map.of("roleName", principal.role()));
    }

    @GetMapping("/me")
    @Operation(summary = "Get the current account",
            description = "Requires a Bearer access token.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    public ApiResponse<AccountResponse> me(@AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.success(authService.me(principal.id()));
    }

    private ResponseEntity<ApiResponse<AuthResponse>> withCookie(
            AuthService.AuthResult result, HttpStatus status,
            HttpServletRequest request, HttpServletResponse response) {
        CsrfToken csrfToken = csrfTokenRepository.generateToken(request);
        AuthResponse body = new AuthResponse(
                result.accessToken(), result.account(), csrfToken.getToken());
        // Registration while email verification is required issues no session: no cookies and
        // no tokens are handed back, the client lands on the verification flow instead.
        if (result.accessToken() == null || result.refreshToken() == null) {
            return ResponseEntity.status(status)
                    .body(ApiResponse.success("Email verification sent", body));
        }
        // Auth cookies first so existing clients that read the first Set-Cookie keep working.
        response.addHeader(HttpHeaders.SET_COOKIE,
                cookieService.create(result.refreshToken()).toString());
        response.addHeader(HttpHeaders.SET_COOKIE,
                cookieService.createAccess(result.accessToken()).toString());
        csrfTokenRepository.saveToken(csrfToken, request, response);
        return ResponseEntity.status(status).body(ApiResponse.success(body));
    }
}
