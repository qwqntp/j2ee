package com.j2ee.tour.messaging;

import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;

public class SecurityEmailRelay {
    public record Event(int version, UUID eventId) {}
    private final SecurityEmailStore store;
    private final JsonMessagePublisher publisher;

    public SecurityEmailRelay(SecurityEmailStore store, JsonMessagePublisher publisher) {
        this.store = store;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${app.rabbitmq.outbox-poll-ms:10000}", scheduler = "securityEmailRelayScheduler")
    public void poll() {
        store.requeueExpiredPreparations();
        relay(UUID.randomUUID());
    }

    void relay(UUID lease) {
        for (UUID id : store.claim(lease)) {
            try {
                publisher.publish("security", new Event(1, id));
                store.published(id, lease);
            } catch (RuntimeException ignored) {
                store.reschedule(id, lease);
            }
        }
    }
}
