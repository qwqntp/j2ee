package com.j2ee.tour.common;

public final class PhoneNumbers {
    private PhoneNumbers() {}

    public static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
