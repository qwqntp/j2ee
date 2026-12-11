package com.j2ee.tour.service;

import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.AccountCreateRequest;
import com.j2ee.tour.dto.request.AccountUpdateRequest;
import com.j2ee.tour.dto.response.AccountResponse;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AccountRoleRepository;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.CustomerRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;

@Service
public class AccountService {
    private final AccountRepository accountRepository;
    private final AccountRoleRepository accountRoleRepository;
    private final PasswordEncoder passwordEncoder;
    // shortcut: nullable via the legacy constructor so existing unit tests keep compiling;
    // the @Autowired constructor always receives the beans and call sites guard on null.
    private final CustomerRepository customerRepository;
    private final BookingRepository bookingRepository;
    // shortcut: optional setter keeps legacy constructors and their unit tests intact.
    private AuditLogService auditLogService;

    @Autowired(required = false)
    public void setAuditLogService(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    private void audit(String type, Long id, String action, Long actor, String details) {
        if (auditLogService != null) auditLogService.record(type, id, action, actor, details);
    }

    public AccountService(AccountRepository accountRepository,
                          AccountRoleRepository accountRoleRepository,
                          PasswordEncoder passwordEncoder) {
        this(accountRepository, accountRoleRepository, passwordEncoder, null, null);
    }

    @Autowired
    public AccountService(AccountRepository accountRepository,
                          AccountRoleRepository accountRoleRepository,
                          PasswordEncoder passwordEncoder,
                          CustomerRepository customerRepository,
                          BookingRepository bookingRepository) {
        this.accountRepository = accountRepository;
        this.accountRoleRepository = accountRoleRepository;
        this.passwordEncoder = passwordEncoder;
        this.customerRepository = customerRepository;
        this.bookingRepository = bookingRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> list(Pageable pageable) {
        return PageResponse.from(accountRepository.findAll(pageable), AccountResponse::from);
    }

    @Transactional(readOnly = true)
    public AccountResponse get(Long id) {
        return AccountResponse.from(find(id));
    }

    @Transactional
    public AccountResponse create(AccountCreateRequest request) {
        if (accountRepository.existsByUsername(request.username())) {
            throw new IllegalStateException("Username is already in use");
        }
        Account account = new Account();
        LocalDateTime now = LocalDateTime.now();
        account.setAccountCreatedAt(now);
        account.setAccountUpdatedAt(now);
        account.setUsername(request.username());
        account.setPassword(passwordEncoder.encode(request.password()));
        account.setAccountEmail(request.email());
        account.setEmailVerified(request.emailVerified());
        account.setStatus(request.status());
        account.setRole(resolveRole(request.roleId()));
        return AccountResponse.from(accountRepository.save(account));
    }

    @Transactional
    public AccountResponse update(Long id, AccountUpdateRequest request, AuthPrincipal caller) {
        if (id.equals(caller.id()) && "ROLE_ADMIN".equals(caller.role())
                && (!Objects.equals(request.status(), 1)
                || !"ROLE_ADMIN".equals(resolveRole(request.roleId()).getRoleName()))) {
            throw new IllegalStateException("Cannot demote or disable your own administrator account");
        }
        return update(id, request);
    }

    @Transactional
    public AccountResponse update(Long id, AccountUpdateRequest request) {
        Account account = find(id);
        accountRepository.findByUsername(request.username())
                .filter(existing -> !existing.getAccountId().equals(id))
                .ifPresent(existing -> {
                    throw new IllegalStateException("Username is already in use");
                });
        AccountRole requestedRole = resolveRole(request.roleId());
        boolean removingAdmin = !"ROLE_ADMIN".equals(requestedRole.getRoleName())
                || !Objects.equals(request.status(), 1);
        if (removingAdmin) {
            assertNotLastActiveAdmin(account);
        }
        boolean passwordChanged = request.password() != null && !request.password().isBlank();
        boolean roleChanged = !Objects.equals(account.getRole().getAccountRoleId(), requestedRole.getAccountRoleId());
        boolean statusChanged = !Objects.equals(account.getStatus(), request.status());
        account.setUsername(request.username());
        if (passwordChanged) {
            account.setPassword(passwordEncoder.encode(request.password()));
        }
        account.setAccountEmail(request.email());
        account.setEmailVerified(request.emailVerified());
        account.setStatus(request.status());
        account.setRole(requestedRole);
        if (passwordChanged || roleChanged || statusChanged) {
            account.setTokenVersion((account.getTokenVersion() == null ? 0 : account.getTokenVersion()) + 1);
        }
        account.setAccountUpdatedAt(LocalDateTime.now());
        AccountResponse response = AccountResponse.from(accountRepository.save(account));
        audit("ACCOUNT", id, "ACCOUNT_ROLE_STATUS", null,
                "role=" + requestedRole.getRoleName() + ",status=" + request.status());
        return response;
    }

    @Transactional
    public void delete(Long id, AuthPrincipal caller) {
        if (id.equals(caller.id()) && "ROLE_ADMIN".equals(caller.role())) {
            throw new IllegalStateException("Cannot delete your own administrator account");
        }
        delete(id);
    }

    @Transactional
    public void delete(Long id) {
        Account account = find(id);
        assertNotLastActiveAdmin(account);
        if (bookingRepository != null
                && bookingRepository.findByAccountAccountId(id, PageRequest.of(0, 1)).hasContent()) {
            throw new IllegalStateException(
                    "Cannot delete account with existing bookings, payments, or invoices");
        }
        if (customerRepository != null) {
            customerRepository.findByAccountAccountId(id).ifPresent(customer -> {
                customerRepository.delete(customer);
                customerRepository.flush();
            });
        }
        accountRepository.delete(account);
    }

    private void assertNotLastActiveAdmin(Account account) {
        boolean activeAdmin = Objects.equals(account.getStatus(), 1)
                && account.getRole() != null
                && "ROLE_ADMIN".equals(account.getRole().getRoleName());
        if (!activeAdmin) {
            return;
        }
        List<Account> activeAdmins = accountRepository.findActiveAdminsForUpdate("ROLE_ADMIN", 1);
        if (activeAdmins.size() <= 1) {
            throw new IllegalStateException("Cannot remove the last active administrator");
        }
    }

    private AccountRole resolveRole(Long roleId) {
        return accountRoleRepository.findById(roleId)
                .orElseThrow(() -> new NoSuchElementException("Account role not found"));
    }

    private Account find(Long id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Account not found"));
    }
}
