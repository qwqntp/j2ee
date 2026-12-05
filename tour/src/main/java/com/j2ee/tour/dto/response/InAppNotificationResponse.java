package com.j2ee.tour.dto.response;

import java.time.OffsetDateTime;

public record InAppNotificationResponse(long id, String type, String title, String message,
                                        String resourceType, Long resourceId,
                                        OffsetDateTime readAt, OffsetDateTime createdAt) {}
