package com.j2ee.tour.service;

import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Customer;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AccountRoleRepository;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountDeleteTest {

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private AccountRoleRepository accountRoleRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private BookingRepository bookingRepository;

    private AccountService accountService;

    @BeforeEach
    void setUp() {
        accountService = new AccountService(accountRepository, accountRoleRepository,
                passwordEncoder, customerRepository, bookingRepository);
    }

    @Test
    void deleteWithCustomerAndNoBookingsDeletesCustomerProfileFirst() {
        Account account = account(5L, role(2L, "ROLE_USER"));
        Customer customer = new Customer();
        customer.setCustomerId(9L);
        customer.setCustomerName("User Five");
        customer.setAccount(account);
        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));
        when(bookingRepository.findByAccountAccountId(eq(5L), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(customerRepository.findByAccountAccountId(5L)).thenReturn(Optional.of(customer));

        accountService.delete(5L);

        InOrder order = inOrder(customerRepository, accountRepository);
        order.verify(customerRepository).delete(customer);
        order.verify(accountRepository).delete(account);
        verify(customerRepository).flush();
    }

    @Test
    void deleteWithBookingsReturnsClearConflictAndDeletesNothing() {
        Account account = account(5L, role(2L, "ROLE_USER"));
        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));
        when(bookingRepository.findByAccountAccountId(eq(5L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(new Booking())));

        assertThatThrownBy(() -> accountService.delete(5L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("bookings")
                .hasMessageContaining("payments")
                .hasMessageContaining("invoices");

        verify(accountRepository, never()).delete(any(Account.class));
        verify(customerRepository, never()).delete(any(Customer.class));
    }

    private AccountRole role(Long id, String name) {
        AccountRole role = new AccountRole();
        role.setAccountRoleId(id);
        role.setRoleName(name);
        return role;
    }

    private Account account(Long id, AccountRole accountRole) {
        Account account = new Account();
        account.setAccountId(id);
        account.setUsername("user05");
        account.setPassword("$2a$10$hash");
        account.setAccountEmail("user05@example.com");
        account.setEmailVerified(1);
        account.setStatus(1);
        account.setTokenVersion(0);
        account.setAccountCreatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        account.setAccountUpdatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        account.setRole(accountRole);
        return account;
    }
}
