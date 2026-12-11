package com.j2ee.tour.service;

import com.j2ee.tour.dto.request.TourSearchCriteria;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
@ConditionalOnProperty(prefix = "app.support", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupportTourTools {

    private final TourService tourService;

    public SupportTourTools(TourService tourService) {
        this.tourService = tourService;
    }

    @Tool(description = "Search the public tour catalogue by optional keyword, maximum price and sort. Returns at most 5 tours. For 'most expensive' questions use sort=priceDesc and for 'cheapest' questions use sort=priceAsc, then answer with the first tour; never pick the most or least expensive tour from an unsorted partial list. Tour names use Vietnamese diacritics; if a search returns no tours, retry once with the accented spelling (for example \"Hội An\") before saying none exist.")
    public Object searchTours(
            @ToolParam(description = "Optional keyword to search tour names and descriptions") String keyword,
            @ToolParam(description = "Optional maximum price in VND; negative values are ignored") BigDecimal maxPrice,
            @ToolParam(description = "Optional sort: newest, priceAsc, priceDesc or dateAsc; unknown values fall back to the default order") String sort) {
        try {
            String normalizedKeyword = keyword == null || keyword.isBlank() ? null : keyword.strip();
            if (normalizedKeyword != null && normalizedKeyword.length() > 100) {
                normalizedKeyword = normalizedKeyword.substring(0, 100);
            }
            BigDecimal normalizedMaxPrice = maxPrice == null || maxPrice.signum() < 0 ? null : maxPrice;
            TourSearchCriteria.Sort normalizedSort;
            try {
                normalizedSort = TourSearchCriteria.parseSort(sort == null ? null : sort.strip());
            } catch (RuntimeException ex) {
                normalizedSort = TourSearchCriteria.Sort.DEFAULT;
            }
            TourSearchCriteria criteria = new TourSearchCriteria(
                    normalizedKeyword, null, null, normalizedMaxPrice, null, null, null, null,
                    normalizedSort);
            return tourService.listTours(0, 5, criteria).content();
        } catch (RuntimeException ex) {
            return "No matching tours found";
        }
    }

    @Tool(description = "Get public details for a single tour by its ID.")
    public Object getTourDetails(
            @ToolParam(description = "ID of the tour to retrieve") Long tourId) {
        try {
            return tourService.getTour(tourId);
        } catch (RuntimeException ex) {
            return "Tour not found";
        }
    }

    @Tool(description = "List bookable departures for a tour by its ID.")
    public Object listTourDepartures(
            @ToolParam(description = "ID of the tour whose departures to list") Long tourId) {
        try {
            return tourService.getDepartures(tourId);
        } catch (RuntimeException ex) {
            return "Departures unavailable";
        }
    }
}
