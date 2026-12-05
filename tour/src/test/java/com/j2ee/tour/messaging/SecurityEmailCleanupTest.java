package com.j2ee.tour.messaging;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SecurityEmailCleanupTest {
    @Test
    void deletesOnlyTerminalOrExpiredSecretsAndProtectsInFlightClaims() {
        var jdbc = mock(JdbcTemplate.class);
        var clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        new SecurityEmailCleanup(jdbc, clock).cleanup();
        verify(jdbc).update(argThat(sql -> sql.contains("LIMIT 100")
                && sql.contains("FOR UPDATE OF s SKIP LOCKED")
                && sql.contains("d.status='SENDING'")
                && sql.contains("'SENT','STALE'")
                && sql.contains("t.expires_at>?")), eq(LocalDateTime.now(clock)));
    }
}
