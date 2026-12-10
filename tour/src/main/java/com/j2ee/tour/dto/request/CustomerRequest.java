package com.j2ee.tour.dto.request;
import com.j2ee.tour.common.ValidPhone;
import com.j2ee.tour.common.PhoneNumbers;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CustomerRequest(
        @NotBlank @Size(max = 255) String name,
        @Email @Size(max = 255) String email,
        @ValidPhone String phone,
        @Size(max = 255) String address,
        LocalDate dateOfBirth,
        Long accountId
) {
    public CustomerRequest { phone = PhoneNumbers.normalize(phone); }
}
