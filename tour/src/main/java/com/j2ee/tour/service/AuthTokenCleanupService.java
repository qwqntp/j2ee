package com.j2ee.tour.service;

import com.j2ee.tour.repository.AuthTokenRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
public class AuthTokenCleanupService {

    private final AuthTokenRepository repository;
    private final Clock clock;

    public AuthTokenCleanupService(AuthTokenRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Runs five minutes after the refresh-token purge in {@link RefreshTokenService}. */
    @Scheduled(cron = "0 5 3 * * *")
    @Transactional
    public void cleanupExpired() {
        repository.deleteExpired(LocalDateTime.now(clock));
    }
}
