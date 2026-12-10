package com.j2ee.tour.messaging;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLSocket;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RabbitFoundationTest {
    @Test
    void inAppQueueAndDeadLetterQueueHaveIndependentDurableRouting() {
        var topology = new RabbitMessagingConfig().notificationTopology();
        var queues = topology.getDeclarablesByType(Queue.class);
        var queue = queues.stream().filter(q -> q.getName().equals("tour.notifications.inapp"))
                .findFirst().orElseThrow();
        var dead = queues.stream().filter(q -> q.getName().equals("tour.notifications.inapp.dead"))
                .findFirst().orElseThrow();
        assertThat(queue.isDurable()).isTrue();
        assertThat(dead.isDurable()).isTrue();
        assertThat(queue.getArguments()).containsEntry("x-dead-letter-exchange", "tour.notifications.dead")
                .containsEntry("x-dead-letter-routing-key", "inapp.dead");
        assertThat(topology.getDeclarablesByType(Binding.class))
                .anySatisfy(b -> {
                    assertThat(b.getDestination()).isEqualTo("tour.notifications.inapp");
                    assertThat(b.getRoutingKey()).isEqualTo("inapp");
                }).anySatisfy(b -> {
                    assertThat(b.getDestination()).isEqualTo("tour.notifications.inapp.dead");
                    assertThat(b.getRoutingKey()).isEqualTo("inapp.dead");
                });
    }
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(RabbitMessagingConfig.class);
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void securityHasIndependentDurableQueueAndDeadLetterRoute() {
        var topology = new RabbitMessagingConfig().notificationTopology();
        var queues = topology.getDeclarablesByType(Queue.class);
        var security = queues.stream().filter(q -> q.getName().equals("tour.notifications.security"))
                .findFirst().orElseThrow();
        var dead = queues.stream().filter(q -> q.getName().equals("tour.notifications.security.dead"))
                .findFirst().orElseThrow();
        assertThat(security.isDurable()).isTrue();
        assertThat(dead.isDurable()).isTrue();
        assertThat(security.getArguments()).containsEntry("x-dead-letter-exchange", "tour.notifications.dead")
                .containsEntry("x-dead-letter-routing-key", "security.dead");
        assertThat(topology.getDeclarablesByType(Binding.class))
                .anySatisfy(b -> {
                    assertThat(b.getDestination()).isEqualTo("tour.notifications.security");
                    assertThat(b.getRoutingKey()).isEqualTo("security");
                })
                .anySatisfy(b -> {
                    assertThat(b.getDestination()).isEqualTo("tour.notifications.security.dead");
                    assertThat(b.getRoutingKey()).isEqualTo("security.dead");
                });
    }

    @Test
    void applicationExcludesAutomaticBrokerFallbackAndMapsEnvironmentPlaceholders() throws Exception {
        var application = com.j2ee.tour.TourApplication.class.getAnnotation(
                org.springframework.boot.autoconfigure.SpringBootApplication.class);
        assertThat(application.excludeName()).contains(
                "org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration");
        assertThat(Class.forName(application.excludeName()[0])).isNotNull();
        var properties = new Properties();
        try (var input = new org.springframework.core.io.ClassPathResource("application.properties")
                .getInputStream()) {
            properties.load(input);
        }
        var configured = runner.withInitializer(context -> context.getEnvironment()
                .getPropertySources().addLast(new org.springframework.core.env.PropertiesPropertySource(
                        "application-properties-without-importing-dotenv", properties)));
        configured.withPropertyValues("RABBITMQ_ENABLED=false",
                "RABBITMQ_URL=invalid-but-disabled").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(CachingConnectionFactory.class);
                });
        configured.withPropertyValues("RABBITMQ_ENABLED=true",
                "RABBITMQ_URL=amqps://user:placeholder@broker.example.invalid/tour").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(CachingConnectionFactory.class);
                    assertThat(context.getBean(CachingConnectionFactory.class).getHost())
                            .isEqualTo("broker.example.invalid");
                });
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void tlsNeverInstallsTrustAllAndEnforcesHostnameVerification(CapturedOutput output) throws Exception {
        var client = RabbitMessagingConfig.clientFactory(
                "amqps://user:placeholder@broker.example.invalid/%2f");
        try (var socket = (SSLSocket) client.getSocketFactory().createSocket()) {
            client.getSocketConfigurator().configure(socket);
            assertThat(socket.getSSLParameters().getEndpointIdentificationAlgorithm()).isEqualTo("HTTPS");
        }
        assertThat(client.getPort()).isEqualTo(5671);
        assertThat(client.getVirtualHost()).isEqualTo("/");
        assertThat(output.getAll()).doesNotContain("TrustEverythingTrustManager", "trusts every certificate");
    }

    @Test
    void retriesHandlerOnlyThreeTimesThenRejectsWithoutRequeue() {
        var attempts = new AtomicInteger();
        ContainerInvocation listener = (channel, message) -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("temporary failure");
        };
        var proxyFactory = new ProxyFactory(listener);
        proxyFactory.addAdvice(new RabbitMessagingConfig().notificationRetryAdvice());
        var proxy = (ContainerInvocation) proxyFactory.getProxy();
        assertThatThrownBy(() -> proxy.invoke(null, message("{}")))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(attempts).hasValue(3);
    }

    @Test
    void retrySucceedsWithoutExhaustionAndContainerUsesSafeDefaults() {
        var attempts = new AtomicInteger();
        ContainerInvocation listener = (channel, message) -> {
            if (attempts.incrementAndGet() < 3) {
                throw new IllegalStateException("temporary failure");
            }
        };
        var config = new RabbitMessagingConfig();
        var proxyFactory = new ProxyFactory(listener);
        proxyFactory.addAdvice(config.notificationRetryAdvice());
        ((ContainerInvocation) proxyFactory.getProxy()).invoke(null, message("{}"));
        assertThat(attempts).hasValue(3);
        var connection = mock(CachingConnectionFactory.class);
        SimpleMessageListenerContainer container = config.notificationListenerContainerFactory(
                connection, config.notificationRetryAdvice()).createListenerContainer();
        assertThat(container.getAcknowledgeMode()).isEqualTo(org.springframework.amqp.core.AcknowledgeMode.AUTO);
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(container, "defaultRequeueRejected"))
                .isEqualTo(false);
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(container, "adviceChain"))
                .isNotNull();
    }

    // The container advises its internal (Channel, Message) invocation, not MessageListener directly.
    interface ContainerInvocation {
        void invoke(com.rabbitmq.client.Channel channel, Message message);
    }

    @Test
    void disabledByDefaultEvenWithInvalidUrl() {
        runner.withPropertyValues("app.rabbitmq.url=not-a-uri").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(CachingConnectionFactory.class);
            assertThat(context).doesNotHaveBean(JsonMessagePublisher.class);
            assertThat(context).doesNotHaveBean(RabbitTemplate.class);
        });
    }

    @Test
    void enabledCreatesSecureConnectionAndDurableRoutingWithoutConnecting() {
        runner.withPropertyValues("app.rabbitmq.enabled=true",
                "app.rabbitmq.url=amqps://user:placeholder@broker.example.invalid:5671/tour")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var connection = context.getBean(CachingConnectionFactory.class);
                    var client = connection.getRabbitConnectionFactory();
                    assertThat(client.isSSL()).isTrue();
                    assertThat(client.getHost()).isEqualTo("broker.example.invalid");
                    assertThat(client.getVirtualHost()).isEqualTo("tour");
                    assertThat(connection.isPublisherConfirms()).isTrue();
                    assertThat(connection.isPublisherReturns()).isTrue();
                    assertThat(context.getBean(RabbitTemplate.class).isMandatoryFor(message("{}"))).isTrue();
                    var topology = context.getBean(Declarables.class);
                    assertThat(topology.getDeclarablesByType(DirectExchange.class))
                            .allSatisfy(exchange -> {
                                assertThat(exchange.isDurable()).isTrue();
                                assertThat(exchange.isAutoDelete()).isFalse();
                            });
                    assertThat(topology.getDeclarablesByType(Queue.class)).hasSize(6)
                            .allSatisfy(queue -> assertThat(queue.isDurable()).isTrue());
                    var email = topology.getDeclarablesByType(Queue.class).stream()
                            .filter(queue -> queue.getName().equals(RabbitMessagingConfig.EMAIL_QUEUE))
                            .findFirst().orElseThrow();
                    assertThat(email.getArguments()).containsEntry("x-dead-letter-exchange",
                            RabbitMessagingConfig.DEAD_EXCHANGE)
                            .containsEntry("x-dead-letter-routing-key", "email.dead");
                    assertThat(topology.getDeclarablesByType(Binding.class))
                            .anySatisfy(binding -> {
                                assertThat(binding.getExchange()).isEqualTo(RabbitMessagingConfig.EXCHANGE);
                                assertThat(binding.getRoutingKey()).isEqualTo("email");
                                assertThat(binding.getDestination()).isEqualTo(RabbitMessagingConfig.EMAIL_QUEUE);
                            }).anySatisfy(binding -> {
                                assertThat(binding.getExchange()).isEqualTo(RabbitMessagingConfig.DEAD_EXCHANGE);
                                assertThat(binding.getRoutingKey()).isEqualTo("email.dead");
                                assertThat(binding.getDestination()).isEqualTo(RabbitMessagingConfig.DEAD_QUEUE);
                            });
                });
    }

    @Test
    void rejectsMissingPlaintextAndUriOptionsWithoutLeakingCredentials() {
        for (String url : new String[] {"", "amqp://user:private-value@broker.invalid/vhost",
                "amqps://user:private-value@broker.invalid/vhost?verify=false", "broken:private-value"}) {
            assertThatThrownBy(() -> RabbitMessagingConfig.clientFactory(url))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("RABBITMQ_URL must be a valid amqps URI without query or fragment")
                    .hasNoCause();
        }
    }

    @Test
    void publishesPersistentJsonAndWaitsForConfirm() {
        RabbitTemplate template = mock(RabbitTemplate.class);
        AtomicReference<Message> sent = new AtomicReference<>();
        doAnswer(call -> {
            sent.set(call.getArgument(2));
            CorrelationData correlation = call.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(template).send(eq(RabbitMessagingConfig.EXCHANGE), eq("email"),
                any(Message.class), any(CorrelationData.class));
        new JsonMessagePublisher(template, mapper, 50).publish("email", Map.of("text", "Xin chào"));
        assertThat(sent.get().getMessageProperties().getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(sent.get().getMessageProperties().getContentType()).isEqualTo("application/json");
        assertThat(sent.get().getMessageProperties().getMessageId()).isNotBlank();
        assertThat(mapper.readTree(sent.get().getBody()).get("text").asString()).isEqualTo("Xin chào");
    }

    @Test
    void nackReturnAndTimeoutFailVisiblyWithoutAutomaticRepublish() {
        for (String failure : new String[] {"nack", "return", "timeout"}) {
            RabbitTemplate template = mock(RabbitTemplate.class);
            doAnswer(call -> {
                CorrelationData correlation = call.getArgument(3);
                if (failure.equals("return")) {
                    correlation.setReturned(new ReturnedMessage(call.getArgument(2), 312,
                            "NO_ROUTE", RabbitMessagingConfig.EXCHANGE, "unknown"));
                }
                if (!failure.equals("timeout")) {
                    correlation.getFuture().complete(new CorrelationData.Confirm(!failure.equals("nack"), null));
                }
                return null;
            }).when(template).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
            assertThatThrownBy(() -> new JsonMessagePublisher(template, mapper, 5)
                    .publish("unknown", Map.of("test", true))).isInstanceOf(AmqpException.class);
            verify(template, times(1)).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        }
    }

    record Payload(String text) {}

    @Test
    void consumesFixedTypeIgnoringUntrustedTypeHeaders() {
        AtomicReference<Payload> handled = new AtomicReference<>();
        Message message = message("{\"text\":\"hello\"}");
        message.getMessageProperties().setHeader("__TypeId__", "java.lang.Runtime");
        new JsonMessageConsumer<>(mapper, Payload.class, handled::set).onMessage(message);
        assertThat(handled.get()).isEqualTo(new Payload("hello"));
    }

    @Test
    void malformedJsonIsRejectedAndHandlerErrorsPropagateForRetry() {
        var consumer = new JsonMessageConsumer<>(mapper, Payload.class, payload -> {
            throw new IllegalStateException("temporary handler failure");
        });
        assertThatThrownBy(() -> consumer.onMessage(message("not json")))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consumer.onMessage(message("null")))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        var wrongType = message("{\"text\":\"hello\"}");
        wrongType.getMessageProperties().setContentType("application/x-java-serialized-object");
        assertThatThrownBy(() -> consumer.onMessage(wrongType))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consumer.onMessage(message("{\"text\":\"hello\"}")))
                .isInstanceOf(IllegalStateException.class);
    }

    private static Message message(String json) {
        var properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(json.getBytes(StandardCharsets.UTF_8), properties);
    }
}
