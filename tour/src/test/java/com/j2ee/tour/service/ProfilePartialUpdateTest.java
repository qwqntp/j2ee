package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.ProfileRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.model.Customer;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfilePartialUpdateTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-10-26T00:00:00Z"),
            ZoneId.of("Asia/Ho_Chi_Minh"));

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private AuthTokenService authTokenService;
    @Mock
    private SecurityMailDispatcher securityMail;
    @Mock
    private RefreshTokenService refreshTokenService;

    private ProfileService profileService;

    @BeforeEach
    void setUp() {
        profileService = new ProfileService(accountRepository, customerRepository,
                authTokenService, securityMail, refreshTokenService, CLOCK);
    }

    @Test
    void omittedFieldsKeepExistingCustomerValues() {
        Account account = account();
        Customer customer = customer();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(customerRepository.findByAccountAccountId(1L)).thenReturn(Optional.of(customer));

        var response = profileService.updateProfile(1L, new ProfileRequest(
                null, null, null, null, null));

        assertThat(response.name()).isEqualTo("Nguyen Van A");
        assertThat(response.phone()).isEqualTo("0901234567");
        assertThat(response.address()).isEqualTo("Da Nang");
        assertThat(response.dateOfBirth()).isEqualTo(LocalDate.of(1990, 1, 2));
        assertThat(customer.getCustomerPhone()).isEqualTo("0901234567");
        verify(customerRepository).save(customer);
        verify(accountRepository, never()).save(any(Account.class));
        verifyNoInteractions(authTokenService, securityMail, refreshTokenService);
    }

    @Test
    void blankOptionalFieldClearsWhileOmittedFieldsArePreserved() {
        Account account = account();
        Customer customer = customer();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(customerRepository.findByAccountAccountId(1L)).thenReturn(Optional.of(customer));

        profileService.updateProfile(1L, new ProfileRequest(
                "Nguyen Van A", null, null, "   ", null));

        assertThat(customer.getCustomerAddress()).isNull();
        assertThat(customer.getCustomerPhone()).isEqualTo("0901234567");
        assertThat(customer.getCustomerDateOfBirth()).isEqualTo(LocalDate.of(1990, 1, 2));
        verify(customerRepository).save(customer);
        verifyNoInteractions(authTokenService, securityMail, refreshTokenService);
    }

    @Test
    void emailChangeIsRejectedBySecureEmailFlow() {
        Account account = account();
        account.setEmailVerified(1);
        Customer customer = customer();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(customerRepository.findByAccountAccountId(1L)).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> profileService.updateProfile(1L, new ProfileRequest(
                "Nguyen Van A", " New@Example.com ", null, null, null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("secure email change flow")
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.CONFLICT));

        assertThat(account.getEmailVerified()).isEqualTo(1);
        assertThat(account.getAccountEmail()).isEqualTo("user01@example.com");
        verify(customerRepository, never()).save(any(Customer.class));
    }

    @Test
    void blankNameIsRejected() {
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account()));

        assertThatThrownBy(() -> profileService.updateProfile(1L, new ProfileRequest(
                "   ", null, null, null, null)))
                .isInstanceOf(ApiException.class)
                .hasMessage("Name is required")
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verifyNoInteractions(customerRepository, authTokenService, securityMail,
                refreshTokenService);
    }

    @Test
    void omittedNameWithoutExistingCustomerIsRejected() {
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account()));
        when(customerRepository.findByAccountAccountId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profileService.updateProfile(1L, new ProfileRequest(
                null, null, null, null, null)))
                .isInstanceOf(ApiException.class)
                .hasMessage("Name is required")
                .satisfies(exception -> assertThat(((ApiException) exception).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(customerRepository, never()).save(any(Customer.class));
        verifyNoInteractions(authTokenService, securityMail, refreshTokenService);
    }

    private Customer customer() {
        Customer customer = new Customer();
        customer.setCustomerId(7L);
        customer.setCustomerName("Nguyen Van A");
        customer.setCustomerEmail("user01@example.com");
        customer.setCustomerPhone("0901234567");
        customer.setCustomerAddress("Da Nang");
        customer.setCustomerDateOfBirth(LocalDate.of(1990, 1, 2));
        return customer;
    }

    private Account account() {
        AccountRole role = new AccountRole();
        role.setAccountRoleId(2L);
        role.setRoleName("ROLE_USER");
        Account account = new Account();
        account.setAccountId(1L);
        account.setUsername("user01");
        account.setPassword("$2a$10$hash");
        account.setAccountEmail("user01@example.com");
        account.setEmailVerified(1);
        account.setStatus(1);
        account.setAccountCreatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        account.setAccountUpdatedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        account.setRole(role);
        return account;
    }
}
