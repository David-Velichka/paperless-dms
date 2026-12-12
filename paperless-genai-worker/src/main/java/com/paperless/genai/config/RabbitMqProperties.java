package com.paperless.genai.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Names of the RabbitMQ exchange, queues and routing keys used by the worker (prefix paperless.rabbitmq).
 * Failed summary jobs and failed summary results are routed to the dead-letter exchange and land in their own dead-letter queue.
 * The application does not start if one of them is blank.
 */
@ConfigurationProperties(prefix = "paperless.rabbitmq")
@Validated
public record RabbitMqProperties(
        @NotBlank String exchange,
        @NotBlank String ocrResultRoutingKey,
        @NotBlank String genaiQueue,
        @NotBlank String genaiResultQueue,
        @NotBlank String genaiResultRoutingKey,
        @NotBlank String deadLetterExchange,
        @NotBlank String genaiDeadLetterQueue,
        @NotBlank String genaiDeadLetterRoutingKey,
        @NotBlank String genaiResultDeadLetterQueue,
        @NotBlank String genaiResultDeadLetterRoutingKey) {
}
