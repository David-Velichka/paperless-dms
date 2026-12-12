package com.paperless.genai.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RabbitMqPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(PropertiesConfig.class);

    @EnableConfigurationProperties(RabbitMqProperties.class)
    static class PropertiesConfig {
    }

    // GIVEN alle RabbitMQ-Namen sind konfiguriert
    // WHEN der Kontext gestartet wird
    // THEN sind die Werte im RabbitMqProperties-Record verfügbar
    @Test
    @DisplayName("valid rabbitmq properties are bound")
    void validProperties_AreBound() {
        contextRunner
                .withPropertyValues(
                        "paperless.rabbitmq.exchange=ex",
                        "paperless.rabbitmq.ocr-result-routing-key=ocr-result-key",
                        "paperless.rabbitmq.genai-queue=queue",
                        "paperless.rabbitmq.genai-result-queue=result-queue",
                        "paperless.rabbitmq.genai-result-routing-key=result-key",
                        "paperless.rabbitmq.dead-letter-exchange=dlx",
                        "paperless.rabbitmq.genai-dead-letter-queue=dlq",
                        "paperless.rabbitmq.genai-dead-letter-routing-key=dead-key",
                        "paperless.rabbitmq.genai-result-dead-letter-queue=result-dlq",
                        "paperless.rabbitmq.genai-result-dead-letter-routing-key=result-dead-key")
                .run(context -> {
                    RabbitMqProperties properties = context.getBean(RabbitMqProperties.class);
                    assertEquals("ex", properties.exchange());
                    assertEquals("ocr-result-key", properties.ocrResultRoutingKey());
                    assertEquals("queue", properties.genaiQueue());
                    assertEquals("result-queue", properties.genaiResultQueue());
                    assertEquals("result-key", properties.genaiResultRoutingKey());
                    assertEquals("dlx", properties.deadLetterExchange());
                    assertEquals("dlq", properties.genaiDeadLetterQueue());
                    assertEquals("dead-key", properties.genaiDeadLetterRoutingKey());
                    assertEquals("result-dlq", properties.genaiResultDeadLetterQueue());
                    assertEquals("result-dead-key", properties.genaiResultDeadLetterRoutingKey());
                });
    }

    // GIVEN der Name der Result-Queue ist leer konfiguriert
    // WHEN der Kontext gestartet wird
    // THEN schlägt der Start mit einer Meldung zu paperless.rabbitmq fehl (Fail Fast)
    @Test
    @DisplayName("blank result queue name stops the start with a clear message")
    void blankResultQueueName_FailsStartup() {
        contextRunner
                .withPropertyValues(
                        "paperless.rabbitmq.exchange=ex",
                        "paperless.rabbitmq.ocr-result-routing-key=ocr-result-key",
                        "paperless.rabbitmq.genai-queue=queue",
                        "paperless.rabbitmq.genai-result-queue= ",
                        "paperless.rabbitmq.genai-result-routing-key=result-key",
                        "paperless.rabbitmq.dead-letter-exchange=dlx",
                        "paperless.rabbitmq.genai-dead-letter-queue=dlq",
                        "paperless.rabbitmq.genai-dead-letter-routing-key=dead-key",
                        "paperless.rabbitmq.genai-result-dead-letter-queue=result-dlq",
                        "paperless.rabbitmq.genai-result-dead-letter-routing-key=result-dead-key")
                .run(context -> {
                    assertNotNull(context.getStartupFailure());
                    assertTrue(context.getStartupFailure().getMessage().contains("paperless.rabbitmq"));
                });
    }
}
