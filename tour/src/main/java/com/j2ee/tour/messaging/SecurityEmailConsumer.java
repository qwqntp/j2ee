package com.j2ee.tour.messaging;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import tools.jackson.databind.json.JsonMapper;
import java.util.UUID;

public class SecurityEmailConsumer {
    private final SecurityEmailStore store;
    private final SecurityEmailDelivery delivery;
    private final JsonMessageConsumer<SecurityEmailRelay.Event> json;

    public SecurityEmailConsumer(SecurityEmailStore store, SecurityEmailDelivery delivery) {
        this.store = store;
        this.delivery = delivery;
        this.json = new JsonMessageConsumer<>(JsonMapper.builder().build(), SecurityEmailRelay.Event.class, this::handle);
    }

    @RabbitListener(queues = RabbitMessagingConfig.SECURITY_QUEUE,
            containerFactory = "notificationListenerContainerFactory")
    public void receive(Message message) { json.onMessage(message); }

    void handle(SecurityEmailRelay.Event event) {
        if (event == null || event.version() != 1 || event.eventId() == null) {
            throw new AmqpRejectAndDontRequeueException("Invalid security email event");
        }
        UUID claim = UUID.randomUUID();
        var state = store.beginPreparation(event.eventId(), claim);
        if (state == SecurityEmailStore.Claim.COMPLETE) return;
        if (state != SecurityEmailStore.Claim.ACQUIRED) throw new SecurityEmailPreSendException();
        try {
            delivery.deliver(event.eventId(), claim);
        } catch (SecurityEmailPreSendException failure) {
            store.releasePreparation(event.eventId(), claim);
            throw failure;
        } catch (RuntimeException ignored) {
            store.ambiguous(event.eventId(), claim);
        }
    }
}
