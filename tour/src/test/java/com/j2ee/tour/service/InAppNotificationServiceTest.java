package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InAppNotificationServiceTest {
    @Test
    void everyReadAndWriteRechecksCurrentRoleForOperatorNotifications() {
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Long.class), eq(7L))).thenReturn(0L);
        when(jdbc.query(anyString(), any(RowMapper.class), eq(7L), eq(20), eq(0L))).thenReturn(List.of());
        when(jdbc.update(anyString(), eq(99L), eq(7L))).thenReturn(1);
        var service = new InAppNotificationService(jdbc);
        service.history(7L, 0, 20);
        service.unread(7L);
        service.markRead(7L, 99L);
        service.markAllRead(7L);
        verify(jdbc, times(2)).queryForObject(contains("ROLE_STAFF"), eq(Long.class), eq(7L));
        verify(jdbc).query(contains("ROLE_STAFF"), any(RowMapper.class), eq(7L), eq(20), eq(0L));
        verify(jdbc).update(contains("ROLE_STAFF"), eq(99L), eq(7L));
        verify(jdbc).update(contains("ROLE_STAFF"), eq(7L));
    }
    @Test
    void historyIsBoundedAndScopedToRecipient() {
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Long.class), eq(7L))).thenReturn(0L);
        when(jdbc.query(anyString(), any(RowMapper.class), eq(7L), eq(20), eq(40L))).thenReturn(List.of());
        var service = new InAppNotificationService(jdbc);
        var page = service.history(7L, 2, 20);
        assertThat(page.content()).isEmpty();
        verify(jdbc).query(contains("WHERE recipient_id=?"), any(RowMapper.class), eq(7L), eq(20), eq(40L));
        assertThatThrownBy(() -> service.history(7L, 0, 101)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.history(7L, -1, 20)).isInstanceOf(ApiException.class);
    }

    @Test
    void unreadAndUpdatesAlwaysUseAuthenticatedRecipient() {
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("read_at IS NULL"), eq(Long.class), eq(7L))).thenReturn(3L);
        when(jdbc.update(contains("notification_id=?"), eq(99L), eq(7L))).thenReturn(0);
        var service = new InAppNotificationService(jdbc);
        assertThat(service.unread(7L)).isEqualTo(3);
        assertThatThrownBy(() -> service.markRead(7L, 99L)).isInstanceOf(java.util.NoSuchElementException.class);
        service.markAllRead(7L);
        verify(jdbc).update(contains("WHERE recipient_id=? AND read_at IS NULL"), eq(7L));
    }
}
