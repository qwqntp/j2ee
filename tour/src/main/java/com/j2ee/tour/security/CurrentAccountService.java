package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.repository.AccountRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class CurrentAccountService {

    // Principals are cached briefly so each authenticated request does not pay a
    // database round trip; lock/status/token-version changes lag at most this TTL.
    private static final Duration PRINCIPAL_TTL = Duration.ofSeconds(30);
    private static final int MAX_CACHED_PRINCIPALS = 10_000;

    private final AccountRepository accountRepository;
    private final Clock clock;
    private final ConcurrentMap<Long, CachedPrincipal> principals = new ConcurrentHashMap<>();

    @Autowired
    public CurrentAccountService(AccountRepository accountRepository) {
        this(accountRepository, Clock.systemUTC());
    }

    CurrentAccountService(AccountRepository accountRepository, Clock clock) {
        this.accountRepository = accountRepository;
        this.clock = clock;
    }

    private record CachedPrincipal(AuthPrincipal principal, Instant expiresAt) {
    }

    @Transactional(readOnly = true)
    public AuthPrincipal load(Long accountId) {
        CachedPrincipal cached = principals.get(accountId);
        if (cached != null && clock.instant().isBefore(cached.expiresAt())) {
            return cached.principal();
        }
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        if (!Integer.valueOf(1).equals(account.getStatus())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }
        AuthPrincipal principal = new AuthPrincipal(
                account.getAccountId(),
                account.getUsername(),
                account.getRole().getRoleName(),
                account.getStatus(),
                account.getEmailVerified(),
                account.getTokenVersion() == null ? 0 : account.getTokenVersion());
        if (principals.size() >= MAX_CACHED_PRINCIPALS) {
            principals.clear();
        }
        principals.put(accountId, new CachedPrincipal(principal, clock.instant().plus(PRINCIPAL_TTL)));
        return principal;
    }
}
