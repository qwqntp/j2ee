package com.j2ee.tour.messaging;

import com.j2ee.tour.service.EmailService;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.rabbitmq.enabled", havingValue = "true")
public class SecurityEmailConfig {
    @Bean
    SecurityTokenCipher securityTokenCipher(@Value("${app.rabbitmq.security-email-key:}") String key) {
        return new SecurityTokenCipher(key);
    }

    @Bean
    SecurityEmailOutbox securityEmailOutbox(JdbcTemplate jdbc, SecurityTokenCipher cipher) {
        return new SecurityEmailOutbox(jdbc, cipher);
    }

    @Bean
    SecurityEmailStore securityEmailStore(JdbcTemplate jdbc) { return new SecurityEmailStore(jdbc); }

    @Bean
    SecurityEmailDelivery securityEmailDelivery(JdbcTemplate jdbc, EmailService mail,
                                                SecurityTokenCipher cipher, Clock clock, SecurityEmailStore store) {
        return new LockedSecurityEmailDelivery(jdbc, mail, cipher, clock, store);
    }

    @Bean
    SecurityEmailConsumer securityEmailConsumer(SecurityEmailStore store, SecurityEmailDelivery delivery) {
        return new SecurityEmailConsumer(store, delivery);
    }

    @Bean
    SecurityEmailRelay securityEmailRelay(SecurityEmailStore store, JsonMessagePublisher publisher) {
        return new SecurityEmailRelay(store, publisher);
    }

    @Bean
    SecurityEmailCleanup securityEmailCleanup(JdbcTemplate jdbc, Clock clock) {
        return new SecurityEmailCleanup(jdbc, clock);
    }

    @Bean
    ThreadPoolTaskScheduler securityEmailRelayScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("security-email-relay-");
        return scheduler;
    }
}
