package com.j2ee.tour.messaging;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Confirms broker acceptance, not execution by a consumer. Never logs payloads or credentials. */
public final class JsonMessagePublisher {
    private final RabbitTemplate template;
    private final JsonMapper mapper;
    private final long confirmTimeoutMillis;

    public JsonMessagePublisher(RabbitTemplate template, JsonMapper mapper, long confirmTimeoutMillis) {
        if (confirmTimeoutMillis <= 0) {
            throw new IllegalArgumentException("Confirm timeout must be positive");
        }
        this.template = Objects.requireNonNull(template);
        this.mapper = Objects.requireNonNull(mapper);
        this.confirmTimeoutMillis = confirmTimeoutMillis;
    }

    public void publish(String routingKey, Object payload) {
        if (routingKey == null || routingKey.isBlank()) {
            throw new IllegalArgumentException("Routing key must not be blank");
        }
        Objects.requireNonNull(payload, "Payload must not be null");
        String id = UUID.randomUUID().toString();
        var properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setContentEncoding("UTF-8");
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setMessageId(id);
        var correlation = new CorrelationData(id);
        try {
            var message = new Message(mapper.writeValueAsBytes(payload), properties);
            template.send(RabbitMessagingConfig.EXCHANGE, routingKey, message, correlation);
            var confirm = correlation.getFuture().get(confirmTimeoutMillis, TimeUnit.MILLISECONDS);
            if (!confirm.ack() || correlation.getReturned() != null) {
                throw new AmqpException("Notification publish was not accepted or routed");
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
            throw new AmqpException("Notification publish interrupted; delivery outcome unknown");
        } catch (Exception ignored) {
            // No exception cause: client exceptions can include connection details or JSON data.
            throw new AmqpException("Notification publish failed; delivery outcome may be unknown");
        }
    }
}
