package com.j2ee.tour.dto.request;
import com.j2ee.tour.common.ValidPhone;
import com.j2ee.tour.common.PhoneNumbers;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record BookingTravelerRequest(
        @NotBlank @Size(max = 255) String fullName,
        @ValidPhone String phone,
        @Email @Size(max = 255) String email,
        @PastOrPresent LocalDate dateOfBirth,
        @Pattern(regexp = "MALE|FEMALE|OTHER") String gender,
        @Size(max = 64) String idDocument
) {
    public BookingTravelerRequest { phone = PhoneNumbers.normalize(phone); }
}
