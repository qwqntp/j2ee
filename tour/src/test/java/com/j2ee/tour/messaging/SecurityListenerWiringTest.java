package com.j2ee.tour.messaging;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.json.JsonMapper;
import static org.mockito.ArgumentMatchers.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SecurityListenerWiringTest {
    interface Invocation { void invoke(com.rabbitmq.client.Channel channel, Message message); }

    private Message event(UUID id) {
        var properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(("{\"version\":1,\"eventId\":\"" + id + "\"}")
                .getBytes(StandardCharsets.UTF_8), properties);
    }

    private Invocation wired(SecurityEmailConsumer consumer) {
        Invocation invocation = (channel, message) -> consumer.receive(message);
        var proxy = new ProxyFactory(invocation);
        proxy.addAdvice(new RabbitMessagingConfig().notificationRetryAdvice());
        return (Invocation) proxy.getProxy();
    }

    @Test
    void realJsonAdapterAndListenerAdviceRetryPreparationThenSuppressDuplicate() {
        var store = mock(SecurityEmailStore.class);
        UUID id = UUID.randomUUID();
        when(store.beginPreparation(eq(id), any())).thenReturn(SecurityEmailStore.Claim.ACQUIRED,
                SecurityEmailStore.Claim.ACQUIRED, SecurityEmailStore.Claim.ACQUIRED, SecurityEmailStore.Claim.COMPLETE);
        var attempts = new AtomicInteger();
        SecurityEmailDelivery delivery = (ignored, claim) -> {
            if (attempts.incrementAndGet() < 3) throw new SecurityEmailPreSendException();
        };
        var listener = wired(new SecurityEmailConsumer(store, delivery));
        listener.invoke(null, event(id));
        listener.invoke(null, event(id));
        assertThat(attempts).hasValue(3);
        verify(store, times(2)).releasePreparation(eq(id), any());
        verify(store, never()).ambiguous(any(), any());
    }

    @Test
    void exhaustedPreSendFailuresAreRejectedForDeadLetterRouting() {
        var store = mock(SecurityEmailStore.class);
        UUID id = UUID.randomUUID();
        when(store.beginPreparation(eq(id), any())).thenReturn(SecurityEmailStore.Claim.ACQUIRED);
        var listener = wired(new SecurityEmailConsumer(store, (ignored, claim) -> {
            throw new SecurityEmailPreSendException();
        }));
        assertThatThrownBy(() -> listener.invoke(null, event(id)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verify(store, times(3)).releasePreparation(eq(id), any());
        verify(store, never()).ambiguous(any(), any());
    }

    @Test
    void realPublisherRecoversFromBrokerFailureAndPublishesOnlyVersionAndEventId() {
        var store = mock(SecurityEmailStore.class);
        var template = mock(RabbitTemplate.class);
        UUID id = UUID.randomUUID(), lease1 = UUID.randomUUID(), lease2 = UUID.randomUUID();
        when(store.claim(lease1)).thenReturn(java.util.List.of(id));
        when(store.claim(lease2)).thenReturn(java.util.List.of(id));
        var captured = new java.util.concurrent.atomic.AtomicReference<Message>();
        var calls = new AtomicInteger();
        doAnswer(call -> {
            if (calls.getAndIncrement() == 0) throw new org.springframework.amqp.AmqpException("offline");
            captured.set(call.getArgument(2));
            CorrelationData correlation = call.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(template).send(eq(RabbitMessagingConfig.EXCHANGE), eq("security"),
                any(Message.class), any(CorrelationData.class));
        var relay = new SecurityEmailRelay(store, new JsonMessagePublisher(template, JsonMapper.builder().build(), 100));
        relay.relay(lease1);
        relay.relay(lease2);
        verify(store).reschedule(id, lease1);
        verify(store).published(id, lease2);
        var body = JsonMapper.builder().build().readTree(captured.get().getBody());
        assertThat(body.size()).isEqualTo(2);
        assertThat(body.get("eventId").asString()).isEqualTo(id.toString());
        assertThat(body.get("version").asInt()).isEqualTo(1);
        assertThat(captured.get().getMessageProperties().getDeliveryMode())
                .isEqualTo(org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT);
    }
}
