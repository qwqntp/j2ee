package com.j2ee.tour.service;

import com.j2ee.tour.dto.response.AuditLogResponse;
import com.j2ee.tour.model.AuditLog;
import com.j2ee.tour.repository.AuditLogRepository;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.security.AuthPrincipal;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditLogServiceTest {
    private final AuditLogRepository repository = mock(AuditLogRepository.class);
    private final AuditLogService service = new AuditLogService(repository,
            Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));

    @Test
    void listUsesCreatedAtAndIdTieBreak() {
        var pageable = org.springframework.data.domain.PageRequest.of(0, 20);
        when(repository.findAllByOrderByCreatedAtDescAuditIdDesc(pageable))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of()));

        var page = service.list(pageable);

        assertThat(page.content()).isEmpty();
        verify(repository).findAllByOrderByCreatedAtDescAuditIdDesc(pageable);
    }

    @Test
    void recordFallsBackToSecurityContextActor() {
        when(repository.save(any(AuditLog.class))).thenAnswer(invocation -> invocation.getArgument(0));
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new AuthPrincipal(42L, "admin", "ROLE_ADMIN"), null, java.util.List.of());
        try {
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(authentication);
            var response = service.record("TOUR", 7L, "TOUR_UPDATE", null, "details");
            assertThat(response.actorAccountId()).isEqualTo(42L);
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }


    @Test
    void recordAppendsAllFields() {
        when(repository.save(any(AuditLog.class))).thenAnswer(invocation -> {
            AuditLog entry = invocation.getArgument(0);
            entry.setAuditId(9L);
            return entry;
        });

        AuditLogResponse response = service.record("TOUR", 7L, "TOUR_UPDATE", 2L, "name=Ha Long");

        assertThat(response.id()).isEqualTo(9L);
        assertThat(response.entityType()).isEqualTo("TOUR");
        assertThat(response.actorAccountId()).isEqualTo(2L);
        assertThat(response.details()).isEqualTo("name=Ha Long");
        assertThat(response.createdAt()).isEqualTo(java.time.LocalDateTime.ofInstant(
                Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        verify(repository).save(any(AuditLog.class));
    }
}
