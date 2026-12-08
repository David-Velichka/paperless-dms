package com.paperless.rest.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Names of the RabbitMQ exchange, queues and routing keys (prefix paperless.rabbitmq).
 * Failed OCR jobs, OCR results, summary jobs and summary results are routed to the dead-letter exchange and land in their own dead-letter queue.
 * The application does not start if one of them is blank.
 */
@ConfigurationProperties(prefix = "paperless.rabbitmq")
@Validated
public record RabbitMqProperties(
        @NotBlank String exchange,
        @NotBlank String ocrQueue,
        @NotBlank String ocrRoutingKey,
        @NotBlank String ocrResultQueue,
        @NotBlank String ocrResultRoutingKey,
        @NotBlank String deadLetterExchange,
        @NotBlank String ocrDeadLetterQueue,
        @NotBlank String ocrDeadLetterRoutingKey,
        @NotBlank String ocrResultDeadLetterQueue,
        @NotBlank String ocrResultDeadLetterRoutingKey,
        @NotBlank String genaiQueue,
        @NotBlank String genaiDeadLetterQueue,
        @NotBlank String genaiDeadLetterRoutingKey,
        @NotBlank String genaiResultQueue,
        @NotBlank String genaiResultRoutingKey,
        @NotBlank String genaiResultDeadLetterQueue,
        @NotBlank String genaiResultDeadLetterRoutingKey) {
}
