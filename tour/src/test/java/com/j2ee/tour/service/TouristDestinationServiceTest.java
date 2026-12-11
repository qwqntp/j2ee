package com.j2ee.tour.service;

import com.j2ee.tour.model.TouristDestination;
import com.j2ee.tour.repository.TouristDestinationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TouristDestinationServiceTest {
    private final TouristDestinationRepository repository = mock(TouristDestinationRepository.class);
    private final TouristDestinationService service =
            new TouristDestinationService(repository, mock(TourCacheInvalidator.class));

    @Test
    void listFiltersByTrimmedSearch() {
        var pageable = PageRequest.of(0, 10);
        var destination = new TouristDestination();
        destination.setDestinationId(1L);
        destination.setDestinationName("Hạ Long");
        destination.setLocation("Quảng Ninh");
        destination.setEntryFee(BigDecimal.TEN);
        when(repository.findByDestinationNameContainingIgnoreCaseOrLocationContainingIgnoreCase(
                "hạ long", "hạ long", pageable))
                .thenReturn(new PageImpl<>(List.of(destination), pageable, 1));

        var page = service.list(pageable, "  hạ long  ");

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().getFirst().name()).isEqualTo("Hạ Long");
        verify(repository, never()).findAll(any(org.springframework.data.domain.Pageable.class));
    }

    @Test
    void listUsesAllRowsWhenSearchIsBlank() {
        var pageable = PageRequest.of(0, 10);
        when(repository.findAll(pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        var page = service.list(pageable, "   ");

        assertThat(page.content()).isEmpty();
        verify(repository, never())
                .findByDestinationNameContainingIgnoreCaseOrLocationContainingIgnoreCase(
                        any(), any(), any());
    }
}
