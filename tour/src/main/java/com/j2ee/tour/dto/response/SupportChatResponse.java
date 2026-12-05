package com.j2ee.tour.dto.response;

public record SupportChatResponse(String answer, String category, boolean escalateToHuman) {
}
