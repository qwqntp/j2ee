package com.j2ee.tour.mapper;

import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class AccountMapperTest {

    @Test
    void toResponsePopulatesEmailVerifiedRoleIdAndTimestamps() {
        Account account = account();
        account.setEmailVerified(1);
        AccountRole role = new AccountRole();
        role.setAccountRoleId(7L);
        role.setRoleName("ROLE_STAFF");
        account.setRole(role);
        account.setAccountCreatedAt(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        account.setAccountUpdatedAt(LocalDateTime.of(2026, 2, 3, 4, 5, 6));

        var response = AccountMapper.toResponse(account);

        assertThat(response.id()).isEqualTo(11L);
        assertThat(response.username()).isEqualTo("user11");
        assertThat(response.email()).isEqualTo("user11@example.com");
        assertThat(response.emailVerified()).isEqualTo(1);
        assertThat(response.status()).isEqualTo(1);
        assertThat(response.roleId()).isEqualTo(7L);
        assertThat(response.roleName()).isEqualTo("ROLE_STAFF");
        assertThat(response.createdAt()).isEqualTo(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        assertThat(response.updatedAt()).isEqualTo(LocalDateTime.of(2026, 2, 3, 4, 5, 6));
    }

    @Test
    void toResponseToleratesMissingRole() {
        Account account = account();
        account.setRole(null);

        var response = AccountMapper.toResponse(account);

        assertThat(response.roleId()).isNull();
        assertThat(response.roleName()).isNull();
        assertThat(response.emailVerified()).isZero();
    }

    private Account account() {
        Account account = new Account();
        account.setAccountId(11L);
        account.setUsername("user11");
        account.setAccountEmail("user11@example.com");
        account.setEmailVerified(0);
        account.setStatus(1);
        return account;
    }
}
