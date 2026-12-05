package com.j2ee.tour.messaging;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "app.rabbitmq.enabled", havingValue = "true")
public class BusinessEmailConsumer {
    private static final Logger log = LoggerFactory.getLogger(BusinessEmailConsumer.class);
    private final BusinessEmailStore store;
    private final BusinessEmailSender sender;
    private final JsonMessageConsumer<BusinessEmailWorkers.EmailEvent> json;

    public BusinessEmailConsumer(BusinessEmailStore store, BusinessEmailSender sender) {
        this.store = store;
        this.sender = sender;
        this.json = new JsonMessageConsumer<>(JsonMapper.builder().build(),
                BusinessEmailWorkers.EmailEvent.class, this::handle);
    }

    @RabbitListener(queues = RabbitMessagingConfig.EMAIL_QUEUE,
            containerFactory = "notificationListenerContainerFactory")
    public void receive(Message message) { json.onMessage(message); }

    void handle(BusinessEmailWorkers.EmailEvent event) {
        if (event.version() != 1 || event.eventId() == null) {
            throw new AmqpRejectAndDontRequeueException("Invalid business email event");
        }
        if (!store.isReminderEligible(event.eventId())) return;
        sender.ensureAvailable();
        var delivery = store.beginDelivery(event.eventId());
        if (delivery == null) return;
        try {
            sender.send(delivery);
        } catch (RuntimeException failure) {
            store.ambiguous(event.eventId());
            log.warn("Business email delivery outcome ambiguous for event {}", event.eventId());
            return;
        }
        store.sent(event.eventId());
    }
}
