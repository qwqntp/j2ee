package com.j2ee.tour.service;

import com.j2ee.tour.dto.request.TourRequest;
import com.j2ee.tour.dto.request.TourSearchCriteria;
import com.j2ee.tour.dto.request.TouristDestinationRequest;
import com.j2ee.tour.model.TouristDestination;
import com.j2ee.tour.repository.TourSearchRepositoryImpl;
import com.j2ee.tour.repository.TouristDestinationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Focused checks for the F6 catalog-search fixes that need no database. */
class CatalogSearchF6Test {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void durationDaysMustBeAtLeastOne() {
        assertThat(violations(request(0, List.of()))).contains("durationDays");
        assertThat(violations(request(-1, List.of()))).contains("durationDays");
        assertThat(violations(request(1, List.of()))).doesNotContain("durationDays");
        // Null stays valid: existing nullable semantics, only < 1 is rejected.
        assertThat(violations(request(null, List.of()))).doesNotContain("durationDays");
    }

    @Test
    void imageUrlsMustBeHttpHttpsUrlsWithinLimit() {
        assertThat(violations(request(1, List.of(
                "https://example.com/a.jpg",
                "http://img/1.jpg",
                "HTTPS://EXAMPLE.COM/x.jpg?y=1"))))
                .noneMatch(path -> path.startsWith("imageUrls"));

        for (String bad : List.of(
                "not-a-url",
                "ftp://example.com/a.jpg",
                "javascript:alert(1)",
                "https://exa mple.com/a.jpg",
                "http://",
                "",
                "https://example.com/" + "a".repeat(512))) {
            assertThat(violations(request(1, List.of(bad))))
                    .as("image URL %s", bad)
                    .anyMatch(path -> path.startsWith("imageUrls"));
        }
    }

    @Test
    void searchQueryIsAccentInsensitiveAndOpenOnly() {
        EntityManager entityManager = mock(EntityManager.class);
        TypedQuery<Long> query = mock(TypedQuery.class);
        when(query.getResultList()).thenReturn(List.of());
        when(query.getSingleResult()).thenReturn(0L);
        List<String> captured = new ArrayList<>();
        when(entityManager.createQuery(anyString(), eq(Long.class))).thenAnswer(invocation -> {
            captured.add(invocation.getArgument(0));
            return query;
        });

        TourSearchCriteria criteria = new TourSearchCriteria(
                "Ha Long", null, null, new BigDecimal("600"),
                null, null, null, null, TourSearchCriteria.Sort.PRICE_ASC);
        new TourSearchRepositoryImpl(entityManager)
                .searchTourIds(criteria, LocalDateTime.now(), PageRequest.of(0, 10));

        assertThat(captured).hasSize(2);
        assertThat(captured.get(0))
                .contains("function('unaccent', t.tourName)")
                .contains("function('unaccent', :keyword)")
                .contains("sortDeparture.departureStatus = 'OPEN'")
                .contains("dep.departureStatus = 'OPEN'")
                .doesNotContain("'FULL'");
    }

    @Test
    void duplicateDestinationNameRejectedCaseInsensitivelyOnCreateAndUpdate() {
        TouristDestinationRepository repository = mock(TouristDestinationRepository.class);
        TouristDestinationService service =
                new TouristDestinationService(repository, mock(TourCacheInvalidator.class));
        TouristDestination haLong = destination(1L, "Ha Long");
        TouristDestination sapa = destination(2L, "Sapa");
        when(repository.findAll()).thenReturn(List.of(haLong, sapa));
        when(repository.findById(1L)).thenReturn(Optional.of(haLong));
        when(repository.findById(2L)).thenReturn(Optional.of(sapa));
        when(repository.save(any(TouristDestination.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertThatThrownBy(() -> service.create(
                new TouristDestinationRequest("ha long", null, null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("A tourist destination with this name already exists");
        verify(repository, never()).save(any());

        assertThatThrownBy(() -> service.update(2L,
                new TouristDestinationRequest("HA LONG", null, null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("A tourist destination with this name already exists");

        // Keeping the same name (only case changes) on the same row is allowed.
        assertThat(service.update(1L,
                new TouristDestinationRequest("ha long", null, null, null)).name())
                .isEqualTo("ha long");
        assertThat(service.create(
                new TouristDestinationRequest("Hue", null, null, null)).name())
                .isEqualTo("Hue");
    }

    @Test
    void existingDuplicateDestinationsDoNotBreakReads() {
        TouristDestinationRepository repository = mock(TouristDestinationRepository.class);
        TouristDestinationService service =
                new TouristDestinationService(repository, mock(TourCacheInvalidator.class));
        var pageable = PageRequest.of(0, 10);
        when(repository.findAll(pageable)).thenReturn(new PageImpl<>(
                List.of(destination(1L, "Ha Long"), destination(2L, "ha long")), pageable, 2));

        assertThat(service.list(pageable).content()).hasSize(2);
    }

    private TourRequest request(Integer durationDays, List<String> imageUrls) {
        return new TourRequest("Tour", "desc", durationDays, "OPEN",
                null, null, null, imageUrls, null, null);
    }

    private Set<String> violations(TourRequest request) {
        return VALIDATOR.validate(request).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    private TouristDestination destination(Long id, String name) {
        TouristDestination destination = new TouristDestination();
        destination.setDestinationId(id);
        destination.setDestinationName(name);
        return destination;
    }
}
