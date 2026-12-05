package com.j2ee.tour.messaging;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.rabbitmq.enabled", havingValue = "true")
public class BusinessEmailWorkers {
    public record EmailEvent(int version, UUID eventId) {}
    private static final Logger log = LoggerFactory.getLogger(BusinessEmailWorkers.class);
    private final BusinessEmailStore store;
    private final JsonMessagePublisher publisher;

    public BusinessEmailWorkers(BusinessEmailStore store, JsonMessagePublisher publisher) {
        this.store = store;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${app.rabbitmq.outbox-poll-ms:10000}",
            scheduler = "businessEmailRelayScheduler")
    public void poll() { relay(UUID.randomUUID()); }

    void relay(UUID lease) {
        for (UUID id : store.claim(lease)) {
            try {
                publisher.publish("email", new EmailEvent(1, id));
                store.published(id, lease);
            } catch (RuntimeException failure) {
                log.warn("Business email publish failed; event remains pending");
                store.reschedule(id, lease);
            }
        }
    }
}
