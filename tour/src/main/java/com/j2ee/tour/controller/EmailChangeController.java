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
    public record PendingEmailState(String pendingEmail) {}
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
    public ApiResponse<PendingEmailState> request(@AuthenticationPrincipal AuthPrincipal principal,
                                     @Valid @RequestBody EmailChangeRequest request) {
        return ApiResponse.success("Verification requested", new PendingEmailState(service.request(principal.id(), request)));
    }

    @PostMapping("/resend")
    public ApiResponse<PendingEmailState> resend(@AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.success("Verification requested", new PendingEmailState(service.resend(principal.id())));
    }

    @PostMapping("/cancel")
    public ApiResponse<PendingEmailState> cancel(@AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.success("Email change cancelled", new PendingEmailState(service.cancel(principal.id())));
    }

    @PostMapping("/verify")
    public ApiResponse<Void> verify(@Valid @RequestBody VerifyEmailRequest request) {
        service.verify(request.token());
        return ApiResponse.success("Email changed; sign in again", null);
    }
}
