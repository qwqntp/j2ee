package com.j2ee.tour.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SupportChatRequest(
        @NotBlank(message = "Message is required")
        @Size(max = 2000, message = "Message is too long")
        String message) {
}
