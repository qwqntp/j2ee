package com.j2ee.tour.service;

import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.TourSearchCriteria;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static com.j2ee.tour.support.ToolReflection.toolNames;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupportTourToolsTest {

    private final TourService tourService = mock(TourService.class);
    private final SupportTourTools tools = new SupportTourTools(tourService);

    @Test
    void searchToursCapsResultsAtFiveAndPassesFilters() {
        when(tourService.listTours(eq(0), eq(5), any()))
                .thenReturn(new PageResponse<>(List.of(), 0, 5, 0, 0, true));

        tools.searchTours("Hoi An", new BigDecimal("3000000"));

        ArgumentCaptor<TourSearchCriteria> captor = ArgumentCaptor.forClass(TourSearchCriteria.class);
        verify(tourService).listTours(eq(0), eq(5), captor.capture());
        assertThat(captor.getValue().keyword()).isEqualTo("Hoi An");
        assertThat(captor.getValue().maxPrice()).isEqualByComparingTo(new BigDecimal("3000000"));
    }

    @Test
    void onlyReadOnlyTourToolsAreExposed() {
        assertThat(toolNames(SupportTourTools.class))
                .containsExactlyInAnyOrder("searchTours", "getTourDetails", "listTourDepartures");
    }

    @Test
    void publicToolsHaveNoAccountOrAdminDependencies() {
        Set<Class<?>> forbidden = Set.of(
                BookingService.class, AccountService.class, ProfileService.class,
                PaymentService.class, AdminService.class);

        for (Field field : SupportTourTools.class.getDeclaredFields()) {
            assertThat(field.getType()).isNotIn(forbidden);
        }
    }
}
