package com.j2ee.tour.service;

import com.j2ee.tour.dto.request.PromotionRequest;
import com.j2ee.tour.model.Promotion;
import com.j2ee.tour.repository.PromotionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PromotionServiceTest {

    private final PromotionRepository repository = mock(PromotionRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private PromotionService service;

    @BeforeEach
    void setUp() {
        service = new PromotionService(repository);
        service.setAuditLogService(auditLogService);
    }

    @Test
    void createAuditsPromotionCreated() {
        when(repository.save(any(Promotion.class))).thenAnswer(invocation -> {
            Promotion promotion = invocation.getArgument(0);
            promotion.setPromotionId(5L);
            return promotion;
        });
        var request = new PromotionRequest("E2E Test Promo", new BigDecimal("10"),
                LocalDate.of(2026, 12, 11), LocalDate.of(2027, 12, 11), "desc", "E2E10", true, null, null);

        service.create(request);

        verify(auditLogService).record(eq("PROMOTION"), eq(5L), eq("PROMOTION_CREATED"), isNull(), eq("E2E10"));
    }

    @Test
    void listWithSearchUsesDerivedQuery() {
        Pageable pageable = PageRequest.of(0, 10);
        when(repository.findByPromotionNameContainingIgnoreCaseOrPromotionCodeContainingIgnoreCase(
                "term", "term", pageable)).thenReturn(new PageImpl<>(List.of()));

        service.list(pageable, "term");

        verify(repository).findByPromotionNameContainingIgnoreCaseOrPromotionCodeContainingIgnoreCase(
                "term", "term", pageable);
        verify(repository, never()).findAll(pageable);
    }

    @Test
    void listWithBlankSearchUsesFindAll() {
        Pageable pageable = PageRequest.of(0, 10);
        when(repository.findAll(pageable)).thenReturn(new PageImpl<>(List.of()));

        service.list(pageable, "  ");

        verify(repository).findAll(pageable);
    }
}
