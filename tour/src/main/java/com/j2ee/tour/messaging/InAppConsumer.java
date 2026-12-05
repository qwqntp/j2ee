package com.j2ee.tour.messaging;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "app.rabbitmq.enabled", havingValue = "true")
public class InAppConsumer {
    private final InAppStore store;
    private final JsonMessageConsumer<InAppRelay.Event> json;

    public InAppConsumer(InAppStore store) {
        this.store = store;
        this.json = new JsonMessageConsumer<>(JsonMapper.builder().build(), InAppRelay.Event.class, this::handle);
    }

    @RabbitListener(queues = RabbitMessagingConfig.INAPP_QUEUE, containerFactory = "notificationListenerContainerFactory")
    public void receive(Message message) { json.onMessage(message); }

    void handle(InAppRelay.Event event) {
        if (event == null || event.version() != 1 || event.deliveryId() == null) {
            throw new AmqpRejectAndDontRequeueException("Invalid in-app event");
        }
        store.consume(event.deliveryId());
    }
}
