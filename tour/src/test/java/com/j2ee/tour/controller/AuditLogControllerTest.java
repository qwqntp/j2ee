package com.j2ee.tour.controller;

import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.security.AuthCookieService;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.security.CurrentAccountService;
import com.j2ee.tour.security.FixedWindowRateLimiter;
import com.j2ee.tour.security.JwtService;
import com.j2ee.tour.security.SecurityConfig;
import com.j2ee.tour.service.AuditLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuditLogController.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class AuditLogControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuditLogService auditLogService;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private CurrentAccountService currentAccountService;
    @MockitoBean
    private AuthCookieService authCookieService;
    @MockitoBean
    private FixedWindowRateLimiter fixedWindowRateLimiter;

    @BeforeEach
    void principals() {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(jwtService.parse("admin-token"))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN"));
        when(currentAccountService.load(1L))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER", 1, 1));
        when(currentAccountService.load(2L))
                .thenReturn(new AuthPrincipal(2L, "admin", "ROLE_ADMIN", 1, 1));
    }

    @Test
    void auditIsAdminOnly() throws Exception {
        mockMvc.perform(get("/api/admin/audit")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/audit").header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audit").header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk());
    }
}
