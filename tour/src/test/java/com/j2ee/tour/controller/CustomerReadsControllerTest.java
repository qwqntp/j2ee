package com.j2ee.tour.controller;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.response.InvoiceResponse;
import com.j2ee.tour.security.AuthCookieService;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.security.CurrentAccountService;
import com.j2ee.tour.security.FixedWindowRateLimiter;
import com.j2ee.tour.security.JwtService;
import com.j2ee.tour.security.SecurityConfig;
import com.j2ee.tour.service.InvoiceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = InvoiceController.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class CustomerReadsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InvoiceService invoiceService;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private CurrentAccountService currentAccountService;
    @MockitoBean
    private AuthCookieService authCookieService;
    @MockitoBean
    private FixedWindowRateLimiter fixedWindowRateLimiter;

    @BeforeEach
    void principal() {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(7L, "user01", "ROLE_USER"));
        when(currentAccountService.load(7L))
                .thenReturn(new AuthPrincipal(7L, "user01", "ROLE_USER", 1, 1));
    }

    @Test
    void invoiceByBookingMeReturns404WhenAbsent() throws Exception {
        when(invoiceService.getByBookingMine(7L, 30L))
                .thenThrow(new java.util.NoSuchElementException("Invoice not found for booking"));

        mockMvc.perform(get("/api/invoices/me/by-booking/30")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isNotFound());
    }

    @Test
    void invoiceByBookingMeRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/invoices/me/by-booking/30"))
                .andExpect(status().isUnauthorized());
    }
}
