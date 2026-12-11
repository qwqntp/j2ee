package com.j2ee.tour.controller;

import com.j2ee.tour.common.ApiResponse;
import com.j2ee.tour.dto.request.EmailChangeRequest;
import com.j2ee.tour.dto.request.VerifyEmailRequest;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.service.EmailChangeService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/email-change")
public class EmailChangeController {
    private final EmailChangeService service;

    public EmailChangeController(EmailChangeService service) {
        this.service = service;
    }

    @PostMapping("/reauth")
    public ApiResponse<Void> reauth(@AuthenticationPrincipal AuthPrincipal principal) {
        service.reauthenticate(principal.id());
        return ApiResponse.success("Reauthentication proof requested", null);
    }

    @PostMapping
    public ApiResponse<Void> request(@AuthenticationPrincipal AuthPrincipal principal,
                                     @Valid @RequestBody EmailChangeRequest request) {
        service.request(principal.id(), request);
        return ApiResponse.success("Verification requested", null);
    }

    @PostMapping("/resend")
    public ApiResponse<Void> resend(@AuthenticationPrincipal AuthPrincipal principal) {
        service.resend(principal.id());
        return ApiResponse.success("Verification requested", null);
    }

    @PostMapping("/cancel")
    public ApiResponse<Void> cancel(@AuthenticationPrincipal AuthPrincipal principal) {
        service.cancel(principal.id());
        return ApiResponse.success("Email change cancelled", null);
    }

    @PostMapping("/verify")
    public ApiResponse<Void> verify(@Valid @RequestBody VerifyEmailRequest request) {
        service.verify(request.token());
        return ApiResponse.success("Email changed; sign in again", null);
    }
}
