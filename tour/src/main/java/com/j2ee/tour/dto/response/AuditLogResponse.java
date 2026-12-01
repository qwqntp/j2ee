package com.j2ee.tour.dto.response;

import com.j2ee.tour.model.AuditLog;

import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        String entityType,
        Long entityId,
        String action,
        Long actorAccountId,
        String details,
        LocalDateTime createdAt
) {
    public static AuditLogResponse from(AuditLog entry) {
        return new AuditLogResponse(
                entry.getAuditId(), entry.getEntityType(), entry.getEntityId(), entry.getAction(),
                entry.getActorAccountId(), entry.getDetails(), entry.getCreatedAt());
    }
}
