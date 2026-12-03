package com.j2ee.tour;

import com.j2ee.tour.dto.request.BookingTravelerRequest;
import com.j2ee.tour.common.GlobalExceptionHandler;
import com.j2ee.tour.controller.ProfileController;
import com.j2ee.tour.service.ProfileService;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class PhoneValidationTest {
    @Test
    void profileEndpointRejectsInvalidPhoneWithFieldError() throws Exception {
        var mvc = standaloneSetup(new ProfileController(mock(ProfileService.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(put("/api/profile").contentType("application/json")
                .content("{\"name\":\"Lan\",\"phone\":\"090abc1234\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.phone").exists());
    }

    @Test
    void optionalPhoneRejectsInvalidNumbers() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (String phone : new String[]{"123", "abc", "090abc1234"}) {
                var request = new BookingTravelerRequest("Lan", phone, null, null, null, null);
                assertThat(validator.validate(request)).as(phone).anyMatch(v -> v.getPropertyPath().toString().equals("phone"));
            }
            for (String phone : new String[]{"", "   ", "0901234567", "+84901234567", "+1 (202) 555-0123"}) {
                var request = new BookingTravelerRequest("Lan", phone, null, null, null, null);
                assertThat(validator.validate(request)).as(phone).isEmpty();
            }
        }
    }

    @Test
    void requestNormalizesWhitespaceAndKeepsDomesticFormat() {
        assertThat(new BookingTravelerRequest("Lan", "  ", null, null, null, null).phone()).isNull();
        assertThat(new BookingTravelerRequest("Lan", " 0901234567 ", null, null, null, null).phone())
                .isEqualTo("0901234567");
    }
}
