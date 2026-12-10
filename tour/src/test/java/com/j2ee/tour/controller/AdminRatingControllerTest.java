package com.j2ee.tour.controller;

import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.security.AuthCookieService;
import com.j2ee.tour.security.CurrentAccountService;
import com.j2ee.tour.security.FixedWindowRateLimiter;
import com.j2ee.tour.security.JwtService;
import com.j2ee.tour.service.TourRatingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminRatingController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Import(GlobalExceptionHandler.class)
class AdminRatingControllerTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private TourRatingService ratingService;
    @MockitoBean private JwtService jwtService;
    @MockitoBean private CurrentAccountService currentAccountService;
    @MockitoBean private FixedWindowRateLimiter fixedWindowRateLimiter;
    @MockitoBean private AuthCookieService authCookieService;

    @Test
    void adminCannotModerateRatings() throws Exception {
        mvc.perform(put("/api/admin/ratings/1")
                        .contentType("application/json")
                        .content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void adminCanDeleteRatings() throws Exception {
        mvc.perform(delete("/api/admin/ratings/1"))
                .andExpect(status().isOk());
    }
}
