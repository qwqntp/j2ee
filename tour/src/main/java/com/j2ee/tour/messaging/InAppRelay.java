package com.j2ee.tour.messaging;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.rabbitmq.enabled", havingValue = "true")
public class InAppRelay {
    public record Event(int version, UUID deliveryId) {}
    private final InAppStore store;
    private final JsonMessagePublisher publisher;

    public InAppRelay(InAppStore store, JsonMessagePublisher publisher) {
        this.store = store;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${app.rabbitmq.outbox-poll-ms:10000}", scheduler = "inAppRelayScheduler")
    public void poll() { relay(UUID.randomUUID()); }

    void relay(UUID lease) {
        for (UUID id : store.claim(lease)) {
            try {
                publisher.publish("inapp", new Event(1, id));
                store.published(id, lease);
            } catch (RuntimeException ignored) {
                store.reschedule(id, lease);
            }
        }
    }
}
