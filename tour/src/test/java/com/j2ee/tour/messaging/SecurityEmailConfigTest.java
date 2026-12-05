package com.j2ee.tour.messaging;

import com.j2ee.tour.service.EmailService;
import java.time.Clock;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class SecurityEmailConfigTest {
    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @org.springframework.transaction.annotation.EnableTransactionManagement
    static class Transactions {
        @org.springframework.context.annotation.Bean
        org.springframework.transaction.PlatformTransactionManager transactionManager() {
            return new org.springframework.jdbc.datasource.DataSourceTransactionManager(
                    mock(javax.sql.DataSource.class));
        }
    }
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SecurityEmailConfig.class)
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(EmailService.class, () -> mock(EmailService.class))
            .withBean(JsonMessagePublisher.class, () -> mock(JsonMessagePublisher.class))
            .withBean(Clock.class, Clock::systemUTC);

    @Test
    void disabledModeDoesNotRequireKeyOrStartWorkers() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(SecurityEmailOutbox.class);
            assertThat(context).doesNotHaveBean(SecurityEmailRelay.class);
        });
    }

    @Test
    void enabledModeRequiresEncryptionKeyAndCreatesSeparateWorkers() {
        runner.withPropertyValues("app.rabbitmq.enabled=true").run(context -> assertThat(context).hasFailed());
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        runner.withPropertyValues("app.rabbitmq.enabled=true", "app.rabbitmq.security-email-key=" + key)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(SecurityEmailOutbox.class);
                    assertThat(context).hasSingleBean(SecurityEmailConsumer.class);
                    assertThat(context).hasBean("securityEmailRelayScheduler");
                });
    }

    @Test
    void configuredOutboxActuallyRequiresAnExistingSpringTransaction() {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        runner.withUserConfiguration(Transactions.class)
                .withPropertyValues("app.rabbitmq.enabled=true", "app.rabbitmq.security-email-key=" + key)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThatThrownBy(() -> context.getBean(SecurityEmailOutbox.class)
                            .enqueue(1L, "x@example.invalid", "PASSWORD_RESET", "synthetic-token"))
                            .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
                });
    }
}
