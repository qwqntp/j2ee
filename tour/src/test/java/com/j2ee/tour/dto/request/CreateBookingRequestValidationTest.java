package com.j2ee.tour.dto.request;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The guest ceiling is configuration-driven (app.booking.max-guests) and
 * enforced in BookingService. A static DTO annotation here would contradict a
 * raised property with a different error shape, so only the universally valid
 * constraints belong on the request record.
 */
class CreateBookingRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void guestCountHasNoStaticMaximum() {
        assertTrue(validator.validate(new CreateBookingRequest(20L, 21, "note")).isEmpty());
    }

    @Test
    void guestCountStillHasAMinimumOfOne() {
        assertEquals(1, validator.validate(new CreateBookingRequest(20L, 0, "note")).size());
    }
}
