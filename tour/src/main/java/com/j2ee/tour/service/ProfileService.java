package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.ProfileRequest;
import com.j2ee.tour.dto.response.ProfileResponse;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Customer;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final AuthTokenService authTokenService;
    private final SecurityMailDispatcher securityMail;
    private final RefreshTokenService refreshTokenService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(Long accountId) {
        Account account = account(accountId);
        Customer customer = customerRepository.findByAccountAccountId(accountId).orElse(null);
        return toResponse(account, customer);
    }

    /**
     * Upserts customer details without changing the authoritative login email.
     * Null request fields keep the existing customer values; blank optional fields clear them.
     */
    @Transactional
    public ProfileResponse updateProfile(Long accountId, ProfileRequest request) {
        Account account = account(accountId);
        validate(request);

        String email = trim(request.email());
        Customer customer = customerRepository.findByAccountAccountId(accountId)
                .orElseGet(() -> {
                    Customer created = new Customer();
                    created.setAccount(account);
                    return created;
                });

        String name = request.name() == null ? customer.getCustomerName() : trim(request.name());
        if (name == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Name is required");
        }

        boolean emailChanged = email != null
                && (account.getAccountEmail() == null
                || !email.equalsIgnoreCase(account.getAccountEmail()));
        if (emailChanged) {
            throw new ApiException(HttpStatus.CONFLICT, "Email must be changed through the secure email change flow");
        }

        customer.setCustomerName(name);
        customer.setCustomerEmail(account.getAccountEmail());
        customer.setCustomerPhone(resolveOptional(request.phone(), customer.getCustomerPhone()));
        customer.setCustomerAddress(resolveOptional(request.address(), customer.getCustomerAddress()));
        customer.setCustomerDateOfBirth(request.dateOfBirth() != null
                ? request.dateOfBirth() : customer.getCustomerDateOfBirth());
        customerRepository.save(customer);

        return toResponse(account, customer);
    }

    private Account account(Long accountId) {
        return accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Account not found"));
    }

    private void validate(ProfileRequest request) {
        // A null name means "keep the existing name" (resolved after the customer row is
        // loaded); a blank name is never valid.
        if (request.name() != null && request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Name is required");
        }
        if (request.dateOfBirth() != null
                && request.dateOfBirth().isAfter(LocalDate.now(clock))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Date of birth must not be in the future");
        }
    }

    private ProfileResponse toResponse(Account account, Customer customer) {
        return new ProfileResponse(
                customer == null ? null : customer.getCustomerId(),
                account.getUsername(),
                account.getAccountEmail(),
                account.getEmailVerified(),
                customer == null ? null : customer.getCustomerName(),
                customer == null ? null : customer.getCustomerPhone(),
                customer == null ? null : customer.getCustomerAddress(),
                customer == null ? null : customer.getCustomerDateOfBirth(),
                account.getPasswordSet() == null || account.getPasswordSet(),
                account.getGoogleSub() != null && !account.getGoogleSub().isBlank(),
                account.getPendingEmail());
    }

    private String resolveOptional(String requested, String existing) {
        return requested == null ? existing : trim(requested);
    }

    private String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
