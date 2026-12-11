package com.j2ee.tour.controller;

import com.j2ee.tour.dto.request.EmailChangeRequest;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.service.EmailChangeService;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class EmailChangeControllerTest {
    @Test
    void mutationsReturnTheLockedAccountsPendingState() {
        EmailChangeService service = mock(EmailChangeService.class);
        EmailChangeController controller = new EmailChangeController(service);
        AuthPrincipal principal = new AuthPrincipal(1L, "user", "ROLE_USER");
        EmailChangeRequest request = new EmailChangeRequest("new@example.com", "secret", null);
        when(service.request(1L, request)).thenReturn("new@example.com");
        when(service.resend(1L)).thenReturn("other@example.com");
        when(service.cancel(1L)).thenReturn(null);
        assertThat(controller.request(principal, request).data().pendingEmail()).isEqualTo("new@example.com");
        assertThat(controller.resend(principal).data().pendingEmail()).isEqualTo("other@example.com");
        assertThat(controller.cancel(principal).data().pendingEmail()).isNull();
    }
}
