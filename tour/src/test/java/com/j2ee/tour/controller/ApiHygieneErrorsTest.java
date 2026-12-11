package com.j2ee.tour.controller;

import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.service.AuthService;
import com.j2ee.tour.service.BookingService;
import com.j2ee.tour.service.CloudinaryUploadService;
import com.j2ee.tour.service.GoogleAuthService;
import com.j2ee.tour.service.RevenueReportService;
import com.j2ee.tour.service.TourDepartureService;
import com.j2ee.tour.security.AuthCookieService;
import com.j2ee.tour.security.CurrentAccountService;
import com.j2ee.tour.security.FixedWindowRateLimiter;
import com.j2ee.tour.security.JwtService;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.MediaType;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({BookingController.class, TourDepartureController.class, AuthController.class,
        AdminUploadController.class, AdminReportController.class})
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Import(GlobalExceptionHandler.class)
class ApiHygieneErrorsTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private BookingService bookingService;
    @MockitoBean private TourDepartureService departureService;
    @MockitoBean private AuthService authService;
    @MockitoBean private GoogleAuthService googleAuthService;
    @MockitoBean private AuthCookieService cookieService;
    @MockitoBean private JwtService jwtService;
    @MockitoBean private CsrfTokenRepository csrfTokenRepository;
    @MockitoBean private CloudinaryUploadService uploadService;
    @MockitoBean private RevenueReportService revenueReportService;
    @MockitoBean private CurrentAccountService currentAccountService;
    @MockitoBean private FixedWindowRateLimiter fixedWindowRateLimiter;

    @Test
    void invalidSortOnBookingsReturns400() throws Exception {
        var invalidSort = mock(PropertyReferenceException.class);
        when(invalidSort.getPropertyName()).thenReturn("bogus");
        when(bookingService.list(any(), any(), any())).thenThrow(invalidSort);
        mockMvc.perform(get("/api/bookings").param("sort", "bogus"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", containsString("Invalid sort")));
    }

    @Test
    void invalidSortOnTourDeparturesReturns400() throws Exception {
        when(departureService.list(any()))
                .thenThrow(new InvalidDataAccessApiUsageException("No property 'bogus' found"));
        mockMvc.perform(get("/api/tour-departures").param("sort", "bogus"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", containsString("Invalid sort")));
    }

    @Test
    void invalidSortWithPropertyCauseReturns400() throws Exception {
        var propertyCause = mock(PropertyReferenceException.class);
        when(propertyCause.getPropertyName()).thenReturn("bogus");
        when(departureService.list(any()))
                .thenThrow(new InvalidDataAccessApiUsageException("Query creation failed", propertyCause));
        mockMvc.perform(get("/api/tour-departures").param("sort", "bogus"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", containsString("Invalid sort")));
    }

    @Test
    void invalidDataAccessUsageWithoutPropertyCauseReturns500() throws Exception {
        when(departureService.list(any()))
                .thenThrow(new InvalidDataAccessApiUsageException("unexpected query failure"));
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            mockMvc.perform(get("/api/tour-departures").param("sort", "bogus"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Internal server error"));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
        assertThat(appender.list).anySatisfy(event ->
                assertThat(event.getLevel().toString()).isEqualTo("ERROR"));
    }

    @Test
    void wrongContentTypeOnLoginReturns415() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("{}"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void missingFilePartOnUploadReturns400() throws Exception {
        mockMvc.perform(multipart("/api/admin/uploads").param("other", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void revenueCsvWithJsonAcceptStillReturnsCsv() throws Exception {
        when(revenueReportService.csv(any(), any())).thenReturn("date,revenue\n2026-01-01,10\n");
        mockMvc.perform(get("/api/admin/reports/revenue.csv")
                        .param("from", "2026-01-01").param("to", "2026-01-31")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(content().string(containsString("2026-01-01")));
    }

    @Test
    void revenueCsvWithHtmlAcceptDoesNotLeakWhitelabel() throws Exception {
        when(revenueReportService.byTourCsv(any(), any())).thenReturn("tour,revenue\nHa Long,10\n");
        mockMvc.perform(get("/api/admin/reports/revenue-by-tour.csv")
                        .param("from", "2026-01-01").param("to", "2026-01-31")
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(content().string(containsString("Ha Long")));
    }

    @Test
    void bookingSizeZeroReturns400() throws Exception {
        mockMvc.perform(get("/api/bookings").param("size", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void bookingSize101Returns400() throws Exception {
        mockMvc.perform(get("/api/bookings").param("size", "101"))
                .andExpect(status().isBadRequest());
    }
}
