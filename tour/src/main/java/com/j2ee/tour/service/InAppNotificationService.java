package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.response.InAppNotificationResponse;
import java.time.OffsetDateTime;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InAppNotificationService {
    private static final String AUTHORIZED = """
             AND (recipient_scope='OWNER' OR EXISTS (
                SELECT 1 FROM accounts a JOIN account_roles r ON r.account_role_id=a.role_id
                WHERE a.account_id=inapp_notifications.recipient_id AND a.status=1
                  AND r.role_name IN ('ROLE_ADMIN','ROLE_STAFF')))
            """;
    private final JdbcTemplate jdbc;

    public InAppNotificationService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public PageResponse<InAppNotificationResponse> history(Long recipientId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid notification pagination");
        }
        long offset = (long) page * size;
        long count = jdbc.queryForObject("SELECT count(*) FROM inapp_notifications WHERE recipient_id=?" + AUTHORIZED,
                Long.class, recipientId);
        var rows = jdbc.query("""
                SELECT notification_id,event_type,title,message,resource_type,resource_id,read_at,created_at
                FROM inapp_notifications WHERE recipient_id=?
                """ + AUTHORIZED + " ORDER BY created_at DESC,notification_id DESC LIMIT ? OFFSET ?",
                (row, n) -> new InAppNotificationResponse(row.getLong(1), row.getString(2), row.getString(3),
                row.getString(4), row.getString(5), row.getObject(6, Long.class),
                row.getObject(7, OffsetDateTime.class), row.getObject(8, OffsetDateTime.class)),
                recipientId, size, offset);
        int pages = (int) Math.min(Integer.MAX_VALUE, (count / size) + (count % size == 0 ? 0 : 1));
        return new PageResponse<>(rows, page, size, count, pages, page >= pages - 1);
    }

    @Transactional(readOnly = true)
    public long unread(Long recipientId) {
        return jdbc.queryForObject("SELECT count(*) FROM inapp_notifications WHERE recipient_id=? AND read_at IS NULL" + AUTHORIZED,
                Long.class, recipientId);
    }

    @Transactional
    public void markRead(Long recipientId, Long id) {
        int updated = jdbc.update("""
                UPDATE inapp_notifications SET read_at=coalesce(read_at,now())
                WHERE notification_id=? AND recipient_id=?
                """ + AUTHORIZED, id, recipientId);
        if (updated == 0) throw new NoSuchElementException("Notification not found");
    }

    @Transactional
    public void markAllRead(Long recipientId) {
        jdbc.update("UPDATE inapp_notifications SET read_at=now() WHERE recipient_id=? AND read_at IS NULL" + AUTHORIZED,
                recipientId);
    }
}
