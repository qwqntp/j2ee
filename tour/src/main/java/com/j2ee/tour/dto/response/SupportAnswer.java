package com.j2ee.tour.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SupportAnswer(String answer, String category, boolean escalateToHuman) {
}
