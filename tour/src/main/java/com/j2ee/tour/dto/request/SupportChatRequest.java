package com.j2ee.tour.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SupportChatRequest(
        @NotBlank
        @Size(max = 2000)
        String message) {
}
