package com.j2ee.tour.messaging;

import java.util.Objects;
import java.util.function.Consumer;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageListener;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

/** Typed adapter for a listener container. Register only when the actual handler is ready. */
public final class JsonMessageConsumer<T> implements MessageListener {
    private final JsonMapper mapper;
    private final Class<T> payloadType;
    private final Consumer<T> handler;

    public JsonMessageConsumer(JsonMapper mapper, Class<T> payloadType, Consumer<T> handler) {
        this.mapper = Objects.requireNonNull(mapper);
        this.payloadType = Objects.requireNonNull(payloadType);
        this.handler = Objects.requireNonNull(handler);
    }

    @Override
    public void onMessage(Message message) {
        T payload;
        try {
            if (!MessageProperties.CONTENT_TYPE_JSON.equals(message.getMessageProperties().getContentType())) {
                throw new IllegalArgumentException();
            }
            // Ignore __TypeId__ and other sender-controlled class names.
            payload = mapper.readValue(message.getBody(), payloadType);
            if (payload == null) {
                throw new IllegalArgumentException();
            }
        } catch (Exception ignored) {
            throw new AmqpRejectAndDontRequeueException("Invalid notification JSON");
        }
        // Let the container retry handler failures and reject to the DLQ after exhaustion.
        handler.accept(payload);
    }
}
