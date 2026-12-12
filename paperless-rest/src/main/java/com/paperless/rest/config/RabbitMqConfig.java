package com.paperless.rest.config;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@EnableConfigurationProperties(RabbitMqProperties.class)
public class RabbitMqConfig {

    // Declared identically in the OCR worker: RabbitMQ refuses a queue redeclared with other arguments
    @Bean
    public Queue ocrQueue(RabbitMqProperties properties) {
        return QueueBuilder.durable(properties.ocrQueue())
                .deadLetterExchange(properties.deadLetterExchange())
                .deadLetterRoutingKey(properties.ocrDeadLetterRoutingKey())
                .build();
    }

    @Bean
    public DirectExchange documentExchange(RabbitMqProperties properties) {
        return new DirectExchange(properties.exchange());
    }

    @Bean
    public Binding ocrBinding(Queue ocrQueue, DirectExchange documentExchange, RabbitMqProperties properties) {
        return BindingBuilder.bind(ocrQueue).to(documentExchange).with(properties.ocrRoutingKey());
    }

    // Result queue and binding are declared identically in the OCR worker, so either app can start first
    @Bean
    public Queue ocrResultQueue(RabbitMqProperties properties) {
        return QueueBuilder.durable(properties.ocrResultQueue())
                .deadLetterExchange(properties.deadLetterExchange())
                .deadLetterRoutingKey(properties.ocrResultDeadLetterRoutingKey())
                .build();
    }

    @Bean
    public Binding ocrResultBinding(Queue ocrResultQueue, DirectExchange documentExchange,
                                   RabbitMqProperties properties) {
        return BindingBuilder.bind(ocrResultQueue).to(documentExchange).with(properties.ocrResultRoutingKey());
    }

    // Dead-letter queue: OCR jobs that were rejected or failed after all retries land here
    @Bean
    public DirectExchange deadLetterExchange(RabbitMqProperties properties) {
        return new DirectExchange(properties.deadLetterExchange());
    }

    @Bean
    public Queue ocrDeadLetterQueue(RabbitMqProperties properties) {
        return new Queue(properties.ocrDeadLetterQueue(), true);
    }

    @Bean
    public Binding ocrDeadLetterBinding(Queue ocrDeadLetterQueue, DirectExchange deadLetterExchange,
                                        RabbitMqProperties properties) {
        return BindingBuilder.bind(ocrDeadLetterQueue).to(deadLetterExchange).with(properties.ocrDeadLetterRoutingKey());
    }

    // OCR results that could not be stored after all retries land here instead of being lost
    @Bean
    public Queue ocrResultDeadLetterQueue(RabbitMqProperties properties) {
        return new Queue(properties.ocrResultDeadLetterQueue(), true);
    }

    @Bean
    public Binding ocrResultDeadLetterBinding(Queue ocrResultDeadLetterQueue, DirectExchange deadLetterExchange,
                                              RabbitMqProperties properties) {
        return BindingBuilder.bind(ocrResultDeadLetterQueue).to(deadLetterExchange)
                .with(properties.ocrResultDeadLetterRoutingKey());
    }

    // The REST server declares the GenAI queue too because it moves the document to SUMMARIZING,
    // so the OCR result event waits here even if the GenAI worker never ran. Declared identically in the worker.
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

    // Summary results of the GenAI worker, declared identically in the worker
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

    // Summary results that could not be stored after all retries land here instead of being lost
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

    // Transacted channel joins the database transaction: the message is only delivered after the DB commit
    @Bean
    public RabbitTemplateCustomizer transactedRabbitTemplate() {
        return rabbitTemplate -> rabbitTemplate.setChannelTransacted(true);
    }

    // Invalid result messages can never succeed, so they are rejected at once instead of being retried
    @Bean
    public RabbitListenerRetrySettingsCustomizer noRetryForInvalidMessages() {
        return settings -> settings.setExceptionExcludes(List.of(AmqpRejectAndDontRequeueException.class));
    }
}
