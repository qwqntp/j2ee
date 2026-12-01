package com.j2ee.tour.controller;

import com.j2ee.tour.common.ApiResponse;
import com.j2ee.tour.dto.response.RefundResponse;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.service.RefundService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/refunds/me")
public class RefundMineController {
    private final RefundService refundService;

    public RefundMineController(RefundService refundService) {
        this.refundService = refundService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<RefundResponse>>> mine(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam(required = false) Long bookingId) {
        return ResponseEntity.ok(ApiResponse.success(refundService.listMine(principal.id(), bookingId)));
    }
}
