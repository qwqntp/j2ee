package com.j2ee.tour.controller;

import com.j2ee.tour.common.ApiResponse;
import com.j2ee.tour.dto.request.SupportChatRequest;
import com.j2ee.tour.dto.response.SupportChatResponse;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.service.SupportChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/support")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.support", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupportChatController {

    private final SupportChatService supportChatService;

    @PostMapping("/chat")
    public ResponseEntity<ApiResponse<SupportChatResponse>> chat(
            @Valid @RequestBody SupportChatRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(supportChatService.chat(request.message(), principal)));
    }
}
