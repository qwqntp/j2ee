package com.j2ee.tour.common;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class PhoneValidator implements ConstraintValidator<ValidPhone, String> {
    private static final PhoneNumberUtil PHONES = PhoneNumberUtil.getInstance();

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) return true;
        String phone = value.trim();
        if (phone.length() > 20 || !phone.matches("\\+?[0-9\\s().-]+")) return false;
        try {
            return PHONES.isValidNumber(PHONES.parse(phone, "VN"));
        } catch (NumberParseException exception) {
            return false;
        }
    }
}
