package com.j2ee.tour.controller;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.service.InAppNotificationService;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class InAppNotificationControllerTest {
    @Test
    void endpointsUseOnlyTheAuthenticatedAccount() {
        var service = mock(InAppNotificationService.class);
        var controller = new InAppNotificationController(service);
        var principal = new AuthPrincipal(7L, "user", "ROLE_USER");
        controller.unread(principal);
        controller.markRead(99L, principal);
        controller.markAllRead(principal);
        verify(service).unread(7L);
        verify(service).markRead(7L, 99L);
        verify(service).markAllRead(7L);
        assertThatThrownBy(() -> controller.unread(null)).isInstanceOf(ApiException.class);
    }
}
