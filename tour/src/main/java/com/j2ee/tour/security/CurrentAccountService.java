package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.repository.AccountRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
public class CurrentAccountService {

    private final AccountRepository accountRepository;

    @Autowired
    public CurrentAccountService(AccountRepository accountRepository) {
        this(accountRepository, Clock.systemUTC());
    }

    CurrentAccountService(AccountRepository accountRepository, Clock clock) {
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public AuthPrincipal load(Long accountId) {
        // Token-version revocation must be observed on every instance immediately.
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
        return principal;
    }
}
