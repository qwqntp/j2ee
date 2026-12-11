package com.j2ee.tour.dto.request;
import com.j2ee.tour.common.ValidPhone;
import com.j2ee.tour.common.PhoneNumbers;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Self-service profile update. Email is optional: an omitted or blank value keeps the current
 * account email. Name is likewise optional in the request: an omitted value keeps the existing
 * customer name, while a blank value is rejected by {@code ProfileService}. Unknown JSON fields
 * (for example {@code accountId}) are ignored.
 */
public record ProfileRequest(
        @Size(max = 255, message = "Name must be at most 255 characters")
        String name,

        @Email(message = "Email must be valid")
        @Size(max = 255, message = "Email must be at most 255 characters")
        String email,

        @ValidPhone String phone,

        @Size(max = 255, message = "Address must be at most 255 characters")
        String address,

        @PastOrPresent(message = "Date of birth must not be in the future")
        LocalDate dateOfBirth
) {
    public ProfileRequest { phone = PhoneNumbers.normalize(phone); }
}
