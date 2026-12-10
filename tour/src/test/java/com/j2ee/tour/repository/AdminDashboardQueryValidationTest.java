package com.j2ee.tour.repository;

import jakarta.persistence.Entity;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThatCode;

class AdminDashboardQueryValidationTest {
    @Test
    void dashboardQueriesAreValidHibernateConstructorProjections() throws Exception {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .build();
        try {
            MetadataSources metadata = new MetadataSources(registry);
            var scanner = new ClassPathScanningCandidateComponentProvider(false);
            scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
            for (var candidate : scanner.findCandidateComponents("com.j2ee.tour.model")) {
                metadata.addAnnotatedClass(Class.forName(candidate.getBeanClassName()));
            }
            try (var factory = metadata.buildMetadata().buildSessionFactory();
                 var session = factory.openSession()) {
                var bookingQuery = BookingRepository.class
                        .getMethod("findRecentBetween", LocalDateTime.class, LocalDateTime.class,
                                org.springframework.data.domain.Pageable.class)
                        .getAnnotation(Query.class).value();
                var paymentQuery = PaymentRepository.class
                        .getMethod("findFailedBetween", LocalDateTime.class, LocalDateTime.class,
                                org.springframework.data.domain.Pageable.class)
                        .getAnnotation(Query.class).value();
                assertThatCode(() -> session.createQuery(bookingQuery)).doesNotThrowAnyException();
                assertThatCode(() -> session.createQuery(paymentQuery)).doesNotThrowAnyException();
            }
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
