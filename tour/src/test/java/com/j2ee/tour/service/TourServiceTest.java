package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.TourSearchCriteria;
import com.j2ee.tour.dto.response.TourDepartureResponse;
import com.j2ee.tour.dto.response.TourResponse;
import com.j2ee.tour.dto.response.TourSummaryResponse;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.model.TourImage;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourRepository;
import com.j2ee.tour.repository.TourStatsProjection;
import com.j2ee.tour.repository.AccommodationRepository;
import com.j2ee.tour.repository.PromotionRepository;
import com.j2ee.tour.repository.TourGuideRepository;
import com.j2ee.tour.repository.TourImageRepository;
import com.j2ee.tour.repository.TouristDestinationRepository;
import com.j2ee.tour.repository.TravelVehicleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.ArgumentCaptor;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TourServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-10-26T00:00:00Z"),
            ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 26, 7, 0);

    private TourRepository tourRepository;
    private TourDepartureRepository departureRepository;
    private TourImageRepository tourImageRepository;
    private TourService tourService;

    @BeforeEach
    void setUp() {
        tourRepository = mock(TourRepository.class);
        departureRepository = mock(TourDepartureRepository.class);
        tourImageRepository = mock(TourImageRepository.class);
        // Real uncached loader: no Spring proxy in this unit test, so every call
        // exercises the batch queries. Cache boundaries are covered by TourCacheTest.
        TourContentCache tourContentCache = new TourContentCache(tourRepository, tourImageRepository);
        tourService = new TourService(tourRepository, departureRepository, CLOCK,
                mock(AccommodationRepository.class),
                mock(TourGuideRepository.class),
                mock(PromotionRepository.class),
                mock(TouristDestinationRepository.class),
                mock(TravelVehicleRepository.class),
                tourImageRepository,
                new GuideOverlapValidator(departureRepository, mock(TourGuideRepository.class)),
                tourContentCache,
                mock(TourCacheInvalidator.class));
    }

    @Test
    void adminListKeepsFullDescriptionForEditing() {
        Tour tour = tour();
        when(tourRepository.searchAdmin(eq(null), eq(null), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tour), PageRequest.of(0, 50), 1));

        PageResponse<TourResponse> page = tourService.list(PageRequest.of(0, 50));

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).description()).isEqualTo(tour.getTourDescription());
    }

    @Test
    void adminListFiltersByKeywordStatusAndSort() {
        Tour tour = tour();
        when(tourRepository.searchAdmin(eq("100!%!_"), eq("OPEN"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tour), PageRequest.of(0, 10), 1));

        PageResponse<TourResponse> page = tourService.list(PageRequest.of(0, 10), " 100%_ ", "open", "newest");

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(tourRepository).searchAdmin(eq("100!%!_"), eq("OPEN"), captor.capture());
        assertThat(captor.getValue().getSort().getOrderFor("tourId").isDescending()).isTrue();
        assertThat(page.content()).hasSize(1);
    }

    @Test
    void adminListRejectsInvalidStatusAndSort() {
        assertThatThrownBy(() -> tourService.list(PageRequest.of(0, 10), null, "BOGUS", null))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> tourService.list(PageRequest.of(0, 10), null, null, "random"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void listToursMapsSummaryAndStats() {
        Tour tour = tour();
        Page<Long> idPage = new PageImpl<>(List.of(1L), PageRequest.of(0, 12), 1);
        TourStatsProjection stats = stats();
        when(tourRepository.searchTourIds(any(), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(idPage);
        when(tourRepository.findAllById(List.of(1L))).thenReturn(List.of(tour));
        when(departureRepository.findStatsByTourIds(anyCollection(), any(LocalDateTime.class)))
                .thenReturn(List.of(stats));
        TourImageRepository.TourImageProjection image = mock(TourImageRepository.TourImageProjection.class);
        when(image.getTourId()).thenReturn(1L);
        when(image.getImageUrl()).thenReturn("https://img/1.jpg");
        when(tourImageRepository.findImageUrlsByTourIds(anyCollection())).thenReturn(List.of(image));

        PageResponse<TourSummaryResponse> result = tourService.listTours(0, 12, criteria(null));

        assertThat(result.content()).hasSize(1);
        TourSummaryResponse summary = result.content().getFirst();
        assertThat(summary.id()).isEqualTo(1L);
        assertThat(summary.name()).isEqualTo("Da Nang - Hoi An");
        assertThat(summary.description()).isEqualTo("Ngay 1: Da Nang");
        assertThat(summary.imageUrl()).isEqualTo("https://img/1.jpg");
        assertThat(summary.priceFrom()).isEqualByComparingTo("4500000");
        assertThat(summary.nextDepartureDate()).isEqualTo(LocalDateTime.of(2026, 11, 1, 8, 0));
        assertThat(summary.seatsAvailable()).isEqualTo(28);
        assertThat(summary.departureCount()).isEqualTo(1);
    }

    @Test
    void listToursSanitizesSearchWildcards() {
        Page<Long> empty = new PageImpl<>(List.of(), PageRequest.of(0, 12), 0);
        when(tourRepository.searchTourIds(any(), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(empty);

        PageResponse<TourSummaryResponse> result = tourService.listTours(0, 12, criteria("  Da%Nang_ "));

        assertThat(result.content()).isEmpty();
        verify(tourRepository).searchTourIds(
                eq(new TourSearchCriteria("DaNang", null, null, null, null, null, null, null,
                        TourSearchCriteria.Sort.DEFAULT)),
                eq(NOW), any(Pageable.class));
        verify(departureRepository, never()).findStatsByTourIds(anyCollection(), any(LocalDateTime.class));
    }

    @Test
    void listToursUsesDefaultsWhenNoUpcomingDeparturesExist() {
        Page<Long> idPage = new PageImpl<>(List.of(1L), PageRequest.of(0, 12), 1);
        when(tourRepository.searchTourIds(any(), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(idPage);
        when(tourRepository.findAllById(List.of(1L))).thenReturn(List.of(tour()));
        when(departureRepository.findStatsByTourIds(anyCollection(), any(LocalDateTime.class)))
                .thenReturn(List.of());

        PageResponse<TourSummaryResponse> result = tourService.listTours(0, 12, criteria(null));

        TourSummaryResponse summary = result.content().getFirst();
        assertThat(summary.priceFrom()).isNull();
        assertThat(summary.nextDepartureDate()).isNull();
        assertThat(summary.seatsAvailable()).isZero();
        assertThat(summary.departureCount()).isZero();
    }

    @Test
    void listToursRejectsInvertedPriceRange() {
        assertThatThrownBy(() -> tourService.listTours(0, 12,
                new TourSearchCriteria(null, null, new BigDecimal("10"),
                        new BigDecimal("5"), null, null, null, null, TourSearchCriteria.Sort.DEFAULT)))
                .isInstanceOf(ApiException.class)
                .hasMessage("minPrice must be less than or equal to maxPrice")
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void listToursRejectsInvertedDateRange() {
        assertThatThrownBy(() -> tourService.listTours(0, 12,
                new TourSearchCriteria(null, null, null, null,
                        LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1),
                        null, null, TourSearchCriteria.Sort.DEFAULT)))
                .isInstanceOf(ApiException.class)
                .hasMessage("startFrom must be on or before startTo");
    }

    @Test
    void listToursRejectsInvertedDurationRange() {
        assertThatThrownBy(() -> tourService.listTours(0, 12,
                new TourSearchCriteria(null, null, null, null, null, null,
                        5, 2, TourSearchCriteria.Sort.DEFAULT)))
                .isInstanceOf(ApiException.class)
                .hasMessage("minDays must be less than or equal to maxDays");
    }

    @Test
    void getTourThrowsNotFoundWhenTourIsNotPublic() {
        when(tourRepository.existsByTourIdAndTourStatus(99L, "OPEN")).thenReturn(false);

        assertThatThrownBy(() -> tourService.getTour(99L))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void getTourUsesUpcomingOpenAndFullDeparturesQuery() {
        Tour tour = tour();
        List<TourDeparture> departures = List.of(
                departure(1L, "OPEN", LocalDateTime.of(2026, 11, 1, 8, 0)),
                departure(2L, "FULL", LocalDateTime.of(2026, 11, 5, 8, 0)));
        when(tourRepository.existsByTourIdAndTourStatus(1L, "OPEN")).thenReturn(true);
        when(tourRepository.findByTourIdAndTourStatus(1L, "OPEN")).thenReturn(Optional.of(tour));
        when(departureRepository
                .findByTourTourIdAndDepartureStatusInAndDepartureStartDateAfterOrderByDepartureStartDateAsc(
                        eq(1L), eq(List.of("OPEN", "FULL")), any(LocalDateTime.class)))
                .thenReturn(departures);

        TourResponse result = tourService.getTour(1L);

        assertThat(result.departures())
                .extracting(TourDepartureResponse::id)
                .containsExactly(1L, 2L);
        assertThat(result.description()).isEqualTo("Ngay 1: Da Nang");
        assertThat(result.itinerary()).containsExactly("Ngay 1: Da Nang", "Ngay 2: Hoi An");
        verify(departureRepository)
                .findByTourTourIdAndDepartureStatusInAndDepartureStartDateAfterOrderByDepartureStartDateAsc(
                        eq(1L), eq(List.of("OPEN", "FULL")), eq(NOW));
    }

    @Test
    void getDeparturesQueriesUpcomingOpenAndFullDepartures() {
        when(tourRepository.existsByTourIdAndTourStatus(1L, "OPEN")).thenReturn(true);
        when(departureRepository
                .findByTourTourIdAndDepartureStatusInAndDepartureStartDateAfterOrderByDepartureStartDateAsc(
                        eq(1L), eq(List.of("OPEN", "FULL")), any(LocalDateTime.class)))
                .thenReturn(List.of(departure(1L, "OPEN", LocalDateTime.of(2026, 11, 1, 8, 0))));

        List<TourDepartureResponse> result = tourService.getDepartures(1L);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().seatsAvailable()).isEqualTo(28);
        verify(tourRepository, never()).findByTourIdAndTourStatus(1L, "OPEN");
        verify(departureRepository)
                .findByTourTourIdAndDepartureStatusInAndDepartureStartDateAfterOrderByDepartureStartDateAsc(
                        eq(1L), eq(List.of("OPEN", "FULL")), eq(NOW));
    }

    @Test
    void getDeparturesThrowsNotFoundWhenTourIsNotPublic() {
        when(tourRepository.existsByTourIdAndTourStatus(99L, "OPEN")).thenReturn(false);

        assertThatThrownBy(() -> tourService.getDepartures(99L))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void catalogKeepsLiveMembershipOrderAndTotals() {
        Page<Long> firstPage = new PageImpl<>(List.of(1L, 2L), PageRequest.of(0, 12), 2);
        Page<Long> secondPage = new PageImpl<>(List.of(2L, 3L), PageRequest.of(0, 3), 3);
        when(tourRepository.searchTourIds(any(), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(firstPage, secondPage);
        when(tourRepository.findAllById(List.of(1L, 2L)))
                .thenReturn(List.of(tour(2L, "Two"), tour(1L, "One")));
        when(tourRepository.findAllById(List.of(2L, 3L)))
                .thenReturn(List.of(tour(3L, "Three"), tour(2L, "Two")));
        when(tourImageRepository.findImageUrlsByTourIds(anyCollection())).thenReturn(List.of());
        when(departureRepository.findStatsByTourIds(anyCollection(), any(LocalDateTime.class)))
                .thenReturn(List.of(), List.of());

        PageResponse<TourSummaryResponse> first = tourService.listTours(0, 12, criteria(null));
        PageResponse<TourSummaryResponse> second = tourService.listTours(0, 12, criteria(null));

        assertThat(first.content()).extracting(TourSummaryResponse::id).containsExactly(1L, 2L);
        assertThat(first.totalElements()).isEqualTo(2);
        assertThat(second.content()).extracting(TourSummaryResponse::id).containsExactly(2L, 3L);
        assertThat(second.content()).extracting(TourSummaryResponse::name)
                .containsExactly("Two", "Three");
        assertThat(second.totalElements()).isEqualTo(3);
        assertThat(second.totalPages()).isEqualTo(1);
    }

    @Test
    void emptyPageSkipsContentAndStats() {
        Page<Long> empty = new PageImpl<>(List.of(), PageRequest.of(0, 12), 0);
        when(tourRepository.searchTourIds(any(), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(empty);

        PageResponse<TourSummaryResponse> result = tourService.listTours(0, 12, criteria(null));

        assertThat(result.content()).isEmpty();
        assertThat(result.totalElements()).isZero();
        assertThat(result.totalPages()).isZero();
        verify(tourRepository, never()).findAllById(anyCollection());
        verify(tourImageRepository, never()).findImageUrlsByTourIds(anyCollection());
        verify(departureRepository, never()).findStatsByTourIds(anyCollection(), any(LocalDateTime.class));
    }

    private TourSearchCriteria criteria(String keyword) {
        return new TourSearchCriteria(keyword, null, null, null, null, null, null, null,
                TourSearchCriteria.Sort.DEFAULT);
    }

    private Tour tour() {
        return tour(1L, "Da Nang - Hoi An");
    }

    private Tour tour(Long id, String name) {
        Tour tour = new Tour();
        tour.setTourId(id);
        tour.setTourName(name);
        tour.setTourDescription("Ngay 1: Da Nang|Ngay 2: Hoi An");
        tour.setTourStatus("OPEN");

        TourImage image = new TourImage();
        image.setImageUrl("https://img/1.jpg");
        image.setTour(tour);
        tour.getTourImages().add(image);
        return tour;
    }

    private TourDeparture departure(Long id, String status, LocalDateTime startDate) {
        TourDeparture departure = new TourDeparture();
        departure.setDepartureId(id);
        departure.setDepartureStatus(status);
        departure.setDepartureStartDate(startDate);
        departure.setDepartureEndDate(startDate.plusDays(2));
        departure.setDepartureCapacity(30);
        departure.setDepartureBookedSlots(2);
        departure.setDeparturePrice(new BigDecimal("4500000"));
        departure.setDepartureCreatedAt(startDate.minusDays(1));
        return departure;
    }

    private TourStatsProjection stats() {        TourStatsProjection stats = mock(TourStatsProjection.class);
        when(stats.getTourId()).thenReturn(1L);
        when(stats.getPriceFrom()).thenReturn(new BigDecimal("4500000"));
        when(stats.getNextDepartureDate()).thenReturn(LocalDateTime.of(2026, 11, 1, 8, 0));
        when(stats.getSeatsAvailable()).thenReturn(28L);
        when(stats.getDepartureCount()).thenReturn(1L);
        return stats;
    }
}
