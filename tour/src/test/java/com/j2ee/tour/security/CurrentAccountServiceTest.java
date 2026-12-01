package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.repository.AccountRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CurrentAccountServiceTest {

    private final AccountRepository accountRepository = mock(AccountRepository.class);
    private final CurrentAccountService service = new CurrentAccountService(accountRepository);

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
