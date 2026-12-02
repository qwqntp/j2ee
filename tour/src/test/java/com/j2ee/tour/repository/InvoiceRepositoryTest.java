package com.j2ee.tour.repository;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceRepositoryTest {

    /**
     * No H2/Testcontainers in this project, so the owner scoping is checked as a
     * repository contract: the JPQL must filter by both the booking id and the
     * booking owner, and both parameters must be bound by name.
     */
    @Test
    void ownedByBookingQueryFiltersByBookingAndOwner() throws Exception {
        Method method = InvoiceRepository.class.getMethod(
                "findOwnedByBooking", Long.class, Long.class);
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(query.value())
                .contains("i.booking.bookingId = :bookingId")
                .contains("i.booking.account.accountId = :accountId");
        assertThat(method.getParameters()[0].getAnnotation(Param.class).value())
                .isEqualTo("bookingId");
        assertThat(method.getParameters()[1].getAnnotation(Param.class).value())
                .isEqualTo("accountId");
    }
}
