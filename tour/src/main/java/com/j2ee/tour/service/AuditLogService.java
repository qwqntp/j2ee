package com.j2ee.tour.service;

import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.response.AuditLogResponse;
import com.j2ee.tour.model.AuditLog;
import com.j2ee.tour.repository.AuditLogRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuditLogService {
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    /** Appends one immutable record. Callers invoke this after the mutation succeeds. */
    @Transactional
    public AuditLogResponse record(String entityType, Long entityId, String action,
                                   Long actorAccountId, String details) {
        AuditLog entry = new AuditLog();
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setAction(action);
        entry.setActorAccountId(actorAccountId != null ? actorAccountId : currentActorId());
        entry.setDetails(details);
        entry.setCreatedAt(LocalDateTime.now(clock));
        return AuditLogResponse.from(auditLogRepository.save(entry));
    }

    private static Long currentActorId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthPrincipal principal) {
            return principal.id();
        }
        return null;
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> list(Pageable pageable) {
        Pageable effective = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        return PageResponse.from(
                auditLogRepository.findAllByOrderByCreatedAtDescAuditIdDesc(effective),
                AuditLogResponse::from);
    }
}
