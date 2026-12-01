package com.j2ee.tour.service;

import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AccountRoleRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountTokenVersionTest {
    @Test
    void roleChangeIncrementsTokenVersion() {
        AccountRepository accounts = mock(AccountRepository.class);
        AccountRoleRepository roles = mock(AccountRoleRepository.class);
        AccountService service = new AccountService(accounts, roles, mock(PasswordEncoder.class));
        AccountRole oldRole = new AccountRole();
        oldRole.setAccountRoleId(1L);
        oldRole.setRoleName("ROLE_USER");
        AccountRole newRole = new AccountRole();
        newRole.setAccountRoleId(2L);
        newRole.setRoleName("ROLE_STAFF");
        Account account = new Account();
        account.setAccountId(5L);
        account.setUsername("user05");
        account.setRole(oldRole);
        account.setStatus(1);
        account.setTokenVersion(4);
        when(accounts.findById(5L)).thenReturn(Optional.of(account));
        when(roles.findById(2L)).thenReturn(Optional.of(newRole));
        when(accounts.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.update(5L, new com.j2ee.tour.dto.request.AccountUpdateRequest(
                "user05", null, "user05@example.com", 1, 1, 2L));

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(captor.capture());
        assertThat(captor.getValue().getTokenVersion()).isEqualTo(5);
    }
}
