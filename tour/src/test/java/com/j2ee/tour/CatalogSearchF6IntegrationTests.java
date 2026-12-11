package com.j2ee.tour;

import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.TourSearchCriteria;
import com.j2ee.tour.dto.request.TouristDestinationRequest;
import com.j2ee.tour.dto.response.TourSummaryResponse;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.model.TouristDestination;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourRepository;
import com.j2ee.tour.repository.TouristDestinationRepository;
import com.j2ee.tour.service.TourService;
import com.j2ee.tour.service.TouristDestinationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * F6 fixes against PostgreSQL: OPEN-only aggregates and accent-insensitive keyword search.
 * Opt-in only: disabled unless RUN_DB_INTEGRATION_TESTS=true, so a plain {@code mvn test}
 * never silently targets the shared (Supabase) datasource from .env. When enabling, point
 * SPRING_DATASOURCE_URL/USERNAME/PASSWORD at a dedicated local test database first.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@EnabledIfEnvironmentVariable(named = "RUN_DB_INTEGRATION_TESTS", matches = "true")
class CatalogSearchF6IntegrationTests {

    @Autowired private TourService tourService;
    @Autowired private TouristDestinationService destinationService;
    @Autowired private TourRepository tourRepository;
    @Autowired private TourDepartureRepository departureRepository;
    @Autowired private TouristDestinationRepository destinationRepository;

    private String prefix;

    @BeforeEach
    void setUp() {
        prefix = "F6SEARCH-" + UUID.randomUUID();
    }

    @Test
    void keywordSearchIsVietnameseAccentInsensitiveAndCaseInsensitive() {
        Tour accented = tour("Hạ Long Bay");
        Tour plain = tour("Ha Long Town");

        PageResponse<TourSummaryResponse> unaccented = search(keyword(prefix + " ha long"));
        PageResponse<TourSummaryResponse> accentedKeyword = search(keyword(prefix + " HẠ LONG"));

        assertThat(ids(unaccented)).containsExactly(accented.getTourId(), plain.getTourId());
        assertThat(ids(accentedKeyword)).containsExactly(accented.getTourId(), plain.getTourId());
    }

    @Test
    void fullDeparturesDoNotSetPriceNextDateOrSeats() {
        Tour mixed = tour("mixed departues");
        departure(mixed, 5, "100.00", "FULL", 10, 10);
        // Truncate to seconds: PostgreSQL TIMESTAMP stores microseconds, Java holds nanos.
        LocalDateTime openStart = LocalDateTime.now().plusDays(20).truncatedTo(ChronoUnit.SECONDS);
        departure(mixed, openStart, "900.00", "OPEN", 30, 2);
        Tour fullOnly = tour("full only");
        departure(fullOnly, 7, "100.00", "FULL", 10, 10);
        Tour openOnly = tour("open only");
        departure(openOnly, 10, "500.00", "OPEN", 20, 0);

        PageResponse<TourSummaryResponse> result = search(keyword(prefix));

        TourSummaryResponse mixedCard = card(result, mixed);
        assertThat(mixedCard.priceFrom()).isEqualByComparingTo("900.00");
        assertThat(mixedCard.nextDepartureDate()).isEqualTo(openStart);
        assertThat(mixedCard.seatsAvailable()).isEqualTo(28);
        // departureCount counts upcoming OPEN+FULL rows (the dates on the detail page).
        assertThat(mixedCard.departureCount()).isEqualTo(2);

        TourSummaryResponse fullCard = card(result, fullOnly);
        assertThat(fullCard.priceFrom()).isNull();
        assertThat(fullCard.nextDepartureDate()).isNull();
        assertThat(fullCard.seatsAvailable()).isZero();
        assertThat(fullCard.departureCount()).isEqualTo(1);

        // Sorting follows the displayed (OPEN-only) price, so the FULL-cheap tour is not first.
        PageResponse<TourSummaryResponse> sorted = search(new TourSearchCriteria(
                prefix, null, null, null, null, null, null, null, TourSearchCriteria.Sort.PRICE_ASC));
        assertThat(ids(sorted)).containsExactly(openOnly.getTourId(), mixed.getTourId(), fullOnly.getTourId());

        // A FULL departure inside the price window must not pull the tour into price-filtered results.
        PageResponse<TourSummaryResponse> filtered = search(new TourSearchCriteria(
                prefix, null, null, new BigDecimal("600"), null, null, null, null,
                TourSearchCriteria.Sort.DEFAULT));
        assertThat(ids(filtered)).containsExactly(openOnly.getTourId());
    }

    @Test
    void duplicateDestinationNameConflictsCaseInsensitively() {
        String name = "F6Dest-" + UUID.randomUUID();
        TouristDestination existing = new TouristDestination();
        existing.setDestinationName(name);
        existing = destinationRepository.save(existing);

        TouristDestination otherEntity = new TouristDestination();
        otherEntity.setDestinationName("F6Other-" + UUID.randomUUID());
        TouristDestination other = destinationRepository.save(otherEntity);

        assertThatThrownBy(() -> destinationService.create(
                new TouristDestinationRequest(name.toLowerCase(), null, null, null)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> destinationService.update(other.getDestinationId(),
                new TouristDestinationRequest(name.toUpperCase(), null, null, null)))
                .isInstanceOf(IllegalStateException.class);
        // Same row keeping its own name in a different case stays editable.
        assertThat(destinationService.update(existing.getDestinationId(),
                new TouristDestinationRequest(name.toUpperCase(), null, null, null)).name())
                .isEqualTo(name.toUpperCase());
    }

    private PageResponse<TourSummaryResponse> search(TourSearchCriteria criteria) {
        return tourService.listTours(0, 50, criteria);
    }

    private TourSearchCriteria keyword(String value) {
        return new TourSearchCriteria(value, null, null, null, null, null, null, null,
                TourSearchCriteria.Sort.DEFAULT);
    }

    private List<Long> ids(PageResponse<TourSummaryResponse> page) {
        return page.content().stream().map(TourSummaryResponse::id).toList();
    }

    private TourSummaryResponse card(PageResponse<TourSummaryResponse> page, Tour tour) {
        return page.content().stream()
                .filter(summary -> summary.id().equals(tour.getTourId()))
                .findFirst()
                .orElseThrow();
    }

    private Tour tour(String label) {
        Tour tour = new Tour();
        tour.setTourName(prefix + " " + label);
        tour.setTourStatus("OPEN");
        tour.setTourDurationDays(3);
        return tourRepository.save(tour);
    }

    private void departure(Tour tour, long daysFromNow, String price, String status,
                           int capacity, int bookedSlots) {
        departure(tour, LocalDateTime.now().plusDays(daysFromNow), price, status, capacity, bookedSlots);
    }

    private void departure(Tour tour, LocalDateTime start, String price, String status,
                           int capacity, int bookedSlots) {
        TourDeparture departure = new TourDeparture();
        departure.setTour(tour);
        departure.setDepartureStartDate(start);
        departure.setDepartureEndDate(start.plusDays(2));
        departure.setDepartureCapacity(capacity);
        departure.setDepartureBookedSlots(bookedSlots);
        departure.setDeparturePrice(new BigDecimal(price));
        departure.setDepartureStatus(status);
        departure.setDepartureCreatedAt(LocalDateTime.now());
        departureRepository.save(departure);
    }
}
