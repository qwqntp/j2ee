package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.repository.AccountRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CurrentAccountServiceTest {

    private final AccountRepository accountRepository = mock(AccountRepository.class);
    private final CurrentAccountService service = new CurrentAccountService(accountRepository);

    @Test
    void immediatelyObservesTokenVersionChanges() {
        Account first = account(7L, "user07", "ROLE_USER", 1, 1);
        Account changed = account(7L, "user07", "ROLE_USER", 1, 1);
        changed.setTokenVersion(1);
        when(accountRepository.findById(7L)).thenReturn(Optional.of(first), Optional.of(changed));
        assertThat(service.load(7L).tokenVersion()).isZero();
        assertThat(service.load(7L).tokenVersion()).isEqualTo(1);
    }

    @Test
    void loadsCurrentRoleStatusAndEmailVerifiedFromDatabase() {
        when(accountRepository.findById(7L))
                .thenReturn(Optional.of(account(7L, "user07", "ROLE_STAFF", 1, 0)));

        AuthPrincipal principal = service.load(7L);

        assertThat(principal).isEqualTo(new AuthPrincipal(7L, "user07", "ROLE_STAFF", 1, 0));
        assertThat(principal.emailVerified()).isZero();
        verify(accountRepository).findById(7L);
    }

    @Test
    void rejectsMissingAccountWithUnauthorized() {
        when(accountRepository.findById(404L)).thenReturn(Optional.empty());

        assertUnauthorized(() -> service.load(404L));
    }

    @Test
    void rejectsDisabledAccountWithUnauthorized() {
        when(accountRepository.findById(8L))
                .thenReturn(Optional.of(account(8L, "disabled", "ROLE_ADMIN", 0, 1)));

        assertUnauthorized(() -> service.load(8L));
    }

    @Test
    void reloadsPrincipalWithinFormerTtl() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T00:00:00Z"));
        CurrentAccountService caching = new CurrentAccountService(accountRepository, clock);
        when(accountRepository.findById(7L))
                .thenReturn(Optional.of(account(7L, "user07", "ROLE_STAFF", 1, 1)));

        AuthPrincipal first = caching.load(7L);
        AuthPrincipal second = caching.load(7L);

        assertThat(second).isEqualTo(first);
        verify(accountRepository, times(2)).findById(7L);
    }

    @Test
    void reloadsPrincipalAfterTtlExpires() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T00:00:00Z"));
        CurrentAccountService caching = new CurrentAccountService(accountRepository, clock);
        when(accountRepository.findById(7L))
                .thenReturn(Optional.of(account(7L, "user07", "ROLE_STAFF", 1, 1)));

        caching.load(7L);
        clock.advance(Duration.ofSeconds(31));
        caching.load(7L);

        verify(accountRepository, times(2)).findById(7L);
    }

    @Test
    void reloadsPrincipalsPerAccountId() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T00:00:00Z"));
        CurrentAccountService caching = new CurrentAccountService(accountRepository, clock);
        when(accountRepository.findById(7L))
                .thenReturn(Optional.of(account(7L, "user07", "ROLE_STAFF", 1, 1)));
        when(accountRepository.findById(8L))
                .thenReturn(Optional.of(account(8L, "user08", "ROLE_USER", 1, 1)));

        caching.load(7L);
        caching.load(8L);
        caching.load(7L);
        caching.load(8L);

        verify(accountRepository, times(2)).findById(7L);
        verify(accountRepository, times(2)).findById(8L);
    }

    @Test
    void doesNotCacheRejectedAccounts() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T00:00:00Z"));
        CurrentAccountService caching = new CurrentAccountService(accountRepository, clock);
        when(accountRepository.findById(9L))
                .thenReturn(Optional.of(account(9L, "disabled", "ROLE_ADMIN", 0, 1)))
                .thenReturn(Optional.of(account(9L, "enabled", "ROLE_ADMIN", 1, 1)));

        assertUnauthorized(() -> caching.load(9L));
        AuthPrincipal principal = caching.load(9L);

        assertThat(principal.username()).isEqualTo("enabled");
        verify(accountRepository, times(2)).findById(9L);
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        private void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static void assertUnauthorized(ThrowingCallable action) {
        assertThatThrownBy(action)
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    private static Account account(Long id, String username, String role,
                                   Integer status, Integer emailVerified) {
        AccountRole accountRole = new AccountRole();
        accountRole.setRoleName(role);
        Account account = new Account();
        account.setAccountId(id);
        account.setUsername(username);
        account.setRole(accountRole);
        account.setStatus(status);
        account.setEmailVerified(emailVerified);
        return account;
    }
}
