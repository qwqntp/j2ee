package com.j2ee.tour.messaging;

import java.net.URI;
import javax.net.ssl.SSLContext;

import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableRabbit
@ConditionalOnProperty(name = "app.rabbitmq.enabled", havingValue = "true")
public class RabbitMessagingConfig {
    public static final String EXCHANGE = "tour.notifications";
    public static final String EMAIL_QUEUE = "tour.notifications.email";
    public static final String DEAD_EXCHANGE = "tour.notifications.dead";
    public static final String DEAD_QUEUE = "tour.notifications.email.dead";
    public static final String SECURITY_QUEUE = "tour.notifications.security";
    public static final String SECURITY_DEAD_QUEUE = "tour.notifications.security.dead";
    public static final String INAPP_QUEUE = "tour.notifications.inapp";
    public static final String INAPP_DEAD_QUEUE = "tour.notifications.inapp.dead";

    @Bean
    CachingConnectionFactory notificationConnectionFactory(@Value("${app.rabbitmq.url:}") String url) {
        var factory = new CachingConnectionFactory(clientFactory(url));
        factory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        factory.setPublisherReturns(true);
        return factory;
    }

    static com.rabbitmq.client.ConnectionFactory clientFactory(String url) {
        try {
            URI uri = new URI(url);
            if (!"amqps".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw new IllegalArgumentException();
            }
            var client = new com.rabbitmq.client.ConnectionFactory();
            // Never rely on a URI parser's TLS defaults: use the JVM CA trust store explicitly.
            var sslContext = SSLContext.getDefault();
            // setUri(amqps) installs trust-all unless a context factory is already present.
            client.setSslContextFactory(host -> sslContext);
            client.useSslProtocol(sslContext);
            client.setUri(uri);
            client.enableHostnameVerification();
            // Spring owns connection recovery, not the Rabbit Java client's recovery loop.
            client.setAutomaticRecoveryEnabled(false);
            client.setConnectionTimeout(5000);
            client.setHandshakeTimeout(5000);
            client.setChannelRpcTimeout(5000);
            client.setRequestedHeartbeat(30);
            return client;
        } catch (Exception ignored) {
            // URI parsing exceptions can contain credentials; do not retain their cause.
            throw new IllegalArgumentException(
                    "RABBITMQ_URL must be a valid amqps URI without query or fragment");
        }
    }

    @Bean
    Declarables notificationTopology() {
        var exchange = new DirectExchange(EXCHANGE, true, false);
        var deadExchange = new DirectExchange(DEAD_EXCHANGE, true, false);
        var email = QueueBuilder.durable(EMAIL_QUEUE)
                .deadLetterExchange(DEAD_EXCHANGE).deadLetterRoutingKey("email.dead").build();
        var dead = QueueBuilder.durable(DEAD_QUEUE).build();
        var security = QueueBuilder.durable(SECURITY_QUEUE)
                .deadLetterExchange(DEAD_EXCHANGE).deadLetterRoutingKey("security.dead").build();
        var securityDead = QueueBuilder.durable(SECURITY_DEAD_QUEUE).build();
        var inapp = QueueBuilder.durable(INAPP_QUEUE)
                .deadLetterExchange(DEAD_EXCHANGE).deadLetterRoutingKey("inapp.dead").build();
        var inappDead = QueueBuilder.durable(INAPP_DEAD_QUEUE).build();
        return new Declarables(exchange, deadExchange, email, dead, security, securityDead, inapp, inappDead,
                BindingBuilder.bind(email).to(exchange).with("email"),
                BindingBuilder.bind(dead).to(deadExchange).with("email.dead"),
                BindingBuilder.bind(security).to(exchange).with("security"),
                BindingBuilder.bind(securityDead).to(deadExchange).with("security.dead"),
                BindingBuilder.bind(inapp).to(exchange).with("inapp"),
                BindingBuilder.bind(inappDead).to(deadExchange).with("inapp.dead"));
    }

    @Bean
    RabbitAdmin notificationRabbitAdmin(CachingConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

    @Bean
    RabbitTemplate notificationRabbitTemplate(CachingConnectionFactory connectionFactory) {
        var template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        // No automatic publish retry: an uncertain send could otherwise duplicate delivery.
        return template;
    }

    @Bean
    JsonMessagePublisher notificationPublisher(RabbitTemplate template) {
        return new JsonMessagePublisher(template, JsonMapper.builder().build(), 5000);
    }

    @Bean
    ThreadPoolTaskScheduler businessEmailRelayScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("business-email-relay-");
        return scheduler;
    }

    @Bean
    ThreadPoolTaskScheduler inAppRelayScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("inapp-relay-");
        return scheduler;
    }

    @Bean
    ThreadPoolTaskScheduler taskScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("scheduled-task-");
        return scheduler;
    }

    @Bean
    MethodInterceptor notificationRetryAdvice() {
        return RetryInterceptorBuilder.stateless()
                .maxRetries(2)
                .backOffOptions(250, 2, 1000)
                .recoverer((message, failure) -> {
                    // Avoid the default recoverer's logging of message bodies/headers.
                    throw new org.springframework.amqp.AmqpRejectAndDontRequeueException(
                            "Notification handling retries exhausted");
                })
                .build();
    }

    @Bean
    SimpleRabbitListenerContainerFactory notificationListenerContainerFactory(
            CachingConnectionFactory connectionFactory, MethodInterceptor notificationRetryAdvice) {
        var factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setAcknowledgeMode(AcknowledgeMode.AUTO);
        factory.setDefaultRequeueRejected(false);
        factory.setPrefetchCount(10);
        factory.setConcurrentConsumers(1);
        factory.setMaxConcurrentConsumers(1);
        factory.setAdviceChain(notificationRetryAdvice);
        return factory;
    }
}
