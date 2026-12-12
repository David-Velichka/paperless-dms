package com.paperless.genai.config;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@EnableConfigurationProperties(RabbitMqProperties.class)
public class RabbitMqConfig {

    // The exchanges and queues below are declared with identical arguments in every app that uses them.
    // RabbitMQ refuses a queue redeclared with other arguments.
    @Bean
    public DirectExchange documentExchange(RabbitMqProperties properties) {
        return new DirectExchange(properties.exchange());
    }

    @Bean
    public DirectExchange deadLetterExchange(RabbitMqProperties properties) {
        return new DirectExchange(properties.deadLetterExchange());
    }

    // Own queue for the OCR result events: the exchange copies every event into this queue and into the REST queue
    @Bean
    public Queue genaiQueue(RabbitMqProperties properties) {
        return QueueBuilder.durable(properties.genaiQueue())
                .deadLetterExchange(properties.deadLetterExchange())
                .deadLetterRoutingKey(properties.genaiDeadLetterRoutingKey())
                .build();
    }

    @Bean
    public Binding genaiBinding(Queue genaiQueue, DirectExchange documentExchange, RabbitMqProperties properties) {
        return BindingBuilder.bind(genaiQueue).to(documentExchange).with(properties.ocrResultRoutingKey());
    }

    // Summary results go back to paperless-rest through this queue
    @Bean
    public Queue genaiResultQueue(RabbitMqProperties properties) {
        return QueueBuilder.durable(properties.genaiResultQueue())
                .deadLetterExchange(properties.deadLetterExchange())
                .deadLetterRoutingKey(properties.genaiResultDeadLetterRoutingKey())
                .build();
    }

    @Bean
    public Binding genaiResultBinding(Queue genaiResultQueue, DirectExchange documentExchange,
                                      RabbitMqProperties properties) {
        return BindingBuilder.bind(genaiResultQueue).to(documentExchange).with(properties.genaiResultRoutingKey());
    }

    // Summary jobs that were rejected or failed after all retries land here
    @Bean
    public Queue genaiDeadLetterQueue(RabbitMqProperties properties) {
        return new Queue(properties.genaiDeadLetterQueue(), true);
    }

    @Bean
    public Binding genaiDeadLetterBinding(Queue genaiDeadLetterQueue, DirectExchange deadLetterExchange,
                                          RabbitMqProperties properties) {
        return BindingBuilder.bind(genaiDeadLetterQueue).to(deadLetterExchange)
                .with(properties.genaiDeadLetterRoutingKey());
    }

    // Summary results that the REST server could not store after all retries land here instead of being lost
    @Bean
    public Queue genaiResultDeadLetterQueue(RabbitMqProperties properties) {
        return new Queue(properties.genaiResultDeadLetterQueue(), true);
    }

    @Bean
    public Binding genaiResultDeadLetterBinding(Queue genaiResultDeadLetterQueue, DirectExchange deadLetterExchange,
                                                RabbitMqProperties properties) {
        return BindingBuilder.bind(genaiResultDeadLetterQueue).to(deadLetterExchange)
                .with(properties.genaiResultDeadLetterRoutingKey());
    }

    @Bean
    public MessageConverter messageConverter() {
        return new JacksonJsonMessageConverter();
    }

    // Invalid messages can never succeed, so they are rejected at once instead of being retried
    @Bean
    public RabbitListenerRetrySettingsCustomizer noRetryForInvalidMessages() {
        return settings -> settings.setExceptionExcludes(List.of(AmqpRejectAndDontRequeueException.class));
    }
}
