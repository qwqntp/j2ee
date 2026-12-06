package com.j2ee.tour.controller;

import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.dto.response.SupportChatResponse;
import com.j2ee.tour.security.AuthCookieService;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.security.CurrentAccountService;
import com.j2ee.tour.security.FixedWindowRateLimiter;
import com.j2ee.tour.security.JwtService;
import com.j2ee.tour.security.SecurityConfig;
import com.j2ee.tour.service.SupportChatService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SupportChatController.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class SupportChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SupportChatService supportChatService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private CurrentAccountService currentAccountService;

    @MockitoBean
    private AuthCookieService authCookieService;

    @MockitoBean
    private FixedWindowRateLimiter fixedWindowRateLimiter;

    @BeforeEach
    void authenticatedUser() {
        when(jwtService.parse("user-token"))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
        when(currentAccountService.load(1L))
                .thenReturn(new AuthPrincipal(1L, "user01", "ROLE_USER"));
    }

    @Test
    void rejectsBlankMessage() throws Exception {
        mockMvc.perform(post("/api/support/chat")
                        .header("Authorization", "Bearer user-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Message is required")));
    }

    @Test
    void rejectsMessageOverTwoThousandCharacters() throws Exception {
        mockMvc.perform(post("/api/support/chat")
                        .header("Authorization", "Bearer user-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + "a".repeat(2001) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Message is too long")));
        verifyNoInteractions(supportChatService);
    }

    @Test
    void returnsTheServiceAnswerForACustomer() throws Exception {
        when(supportChatService.chat(anyString(), any()))
                .thenReturn(new SupportChatResponse("Hello", "POLICY", false));

        mockMvc.perform(post("/api/support/chat")
                        .header("Authorization", "Bearer user-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hello?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer").value("Hello"));
    }

    @Nested
    @TestPropertySource(properties = "app.support.enabled=false")
    class SupportDisabled {

        @Test
        void endpointIsAbsentWhenSupportIsDisabled() throws Exception {
            mockMvc.perform(post("/api/support/chat")
                            .header("Authorization", "Bearer user-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"message\":\"Hello?\"}"))
                    .andExpect(status().isNotFound());
        }
    }
}
