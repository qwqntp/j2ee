package com.j2ee.tour.service;

import com.j2ee.tour.model.AuthToken;
import com.j2ee.tour.repository.AuthTokenRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class AuthTokenCleanupServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 30, 3, 5);
    private static final Clock CLOCK =
            Clock.fixed(NOW.atZone(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);

    private final AuthTokenRepository repository = mock(AuthTokenRepository.class);
    private final AuthTokenCleanupService service = new AuthTokenCleanupService(repository, CLOCK);

    @Test
    void cleanupExpiredDeletesOnlyTokensExpiredAtNow() {
        AuthToken expired = token("expired", NOW.minusSeconds(1));
        AuthToken unexpired = token("unexpired", NOW.plusSeconds(1));
        List<AuthToken> stored = new ArrayList<>(List.of(expired, unexpired));
        doAnswer(invocation -> {
            LocalDateTime cutoff = invocation.getArgument(0);
            stored.removeIf(token -> token.getExpiresAt().isBefore(cutoff));
            return 1;
        }).when(repository).deleteExpired(any(LocalDateTime.class));

        service.cleanupExpired();

        assertThat(stored).containsExactly(unexpired);
        verify(repository).deleteExpired(NOW);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void deleteExpiredQueryUsesStrictExpiresAtCutoff() throws Exception {
        Method method = AuthTokenRepository.class.getMethod("deleteExpired", LocalDateTime.class);
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(query.value()).contains("token.expiresAt < :now");
    }

    @Test
    void cleanupExpiredRunsFiveMinutesPastThree() throws Exception {
        Method method = AuthTokenCleanupService.class.getMethod("cleanupExpired");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);

        assertThat(scheduled).isNotNull();
        assertThat(scheduled.cron()).isEqualTo("0 5 3 * * *");
    }

    private AuthToken token(String hash, LocalDateTime expiresAt) {
        AuthToken token = new AuthToken();
        token.setTokenHash(hash);
        token.setExpiresAt(expiresAt);
        return token;
    }
}
