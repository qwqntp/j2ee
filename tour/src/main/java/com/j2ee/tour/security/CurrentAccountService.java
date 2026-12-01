package com.j2ee.tour.security;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.repository.AccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CurrentAccountService {

    private final AccountRepository accountRepository;

    public CurrentAccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public AuthPrincipal load(Long accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token"));
        if (!Integer.valueOf(1).equals(account.getStatus())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }
        return new AuthPrincipal(
                account.getAccountId(),
                account.getUsername(),
                account.getRole().getRoleName(),
                account.getStatus(),
                account.getEmailVerified(),
                account.getTokenVersion() == null ? 0 : account.getTokenVersion());
    }
}
