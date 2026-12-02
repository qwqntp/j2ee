package com.j2ee.tour.repository;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static guard for the JPQL constructor-expression binary name of the nested
 * {@code AdminStatsResponse.DashboardItem} record. JPQL requires the JVM binary name
 * ({@code AdminStatsResponse$DashboardItem}), not the dotted source name.
 *
 * <p>This only guards the annotation text. The authoritative validation is a real Spring Boot
 * startup with Hibernate query validation, recorded in Task 2b and the verification evidence doc.
 */
class NestedConstructorQuerySyntaxTest {

    private static final String BINARY_NAME = "AdminStatsResponse$DashboardItem(";
    private static final String SOURCE_NAME = "AdminStatsResponse.DashboardItem(";

    @Test
    void findRecentBetweenUsesNestedRecordBinaryNameAndFullProjection() {
        String value = queryValue(BookingRepository.class, "findRecentBetween");

        assertNestedConstructor(value, "findRecentBetween");
        assertThat(value)
                .as("findRecentBetween must select all five DashboardItem arguments")
                .contains("b.bookingId, b.bookingCode, b.bookingTotalAmount, b.bookingStatus, b.bookingCreatedAt)");
    }

    @Test
    void findFailedBetweenUsesNestedRecordBinaryNameAndFullProjection() {
        String value = queryValue(PaymentRepository.class, "findFailedBetween");

        assertNestedConstructor(value, "findFailedBetween");
        assertThat(value)
                .as("findFailedBetween must select all five DashboardItem arguments")
                .contains("p.paymentId, p.paymentProviderTxnId, p.paymentAmount, p.paymentStatus, p.paymentCreatedAt)");
    }

    private static String queryValue(Class<?> repository, String methodName) {
        Method method = Arrays.stream(repository.getDeclaredMethods())
                .filter(candidate -> candidate.getName().equals(methodName))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "No method " + methodName + " declared on " + repository.getSimpleName()));
        Query query = method.getAnnotation(Query.class);
        assertThat(query).as("%s must carry @Query", methodName).isNotNull();
        return query.value();
    }

    private static void assertNestedConstructor(String value, String methodName) {
        assertThat(value)
                .as("%s must use the JVM binary name with '$'", methodName)
                .contains(BINARY_NAME);
        assertThat(value)
                .as("%s must not use the dotted source name", methodName)
                .doesNotContain(SOURCE_NAME);
    }
}
