package com.paperless.genai.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RabbitMqConfigTest {

    // Same names as in application.yaml
    private final RabbitMqProperties properties = new RabbitMqProperties(
            "paperless.document.exchange", "document.ocr.result",
            "paperless.genai.queue", "paperless.genai.result.queue", "document.genai.result",
            "paperless.dlx",
            "paperless.genai.dlq", "document.genai.dead",
            "paperless.genai.result.dlq", "document.genai.result.dead");

    private final RabbitMqConfig config = new RabbitMqConfig();

    // GIVEN die konfigurierten RabbitMQ-Namen
    // WHEN die GenAI-Queue deklariert wird
    // THEN ist sie dauerhaft und leitet abgelehnte Jobs an die Dead-Letter-Queue weiter (gleich wie im REST-Server)
    @Test
    void genaiQueue_HasDeadLetterArguments() {
        Queue queue = config.genaiQueue(properties);

        assertEquals("paperless.genai.queue", queue.getName());
        assertTrue(queue.isDurable());
        assertEquals(Map.of("x-dead-letter-exchange", "paperless.dlx",
                "x-dead-letter-routing-key", "document.genai.dead"), queue.getArguments());
    }

    // GIVEN die konfigurierten RabbitMQ-Namen
    // WHEN die GenAI-Result-Queue deklariert wird
    // THEN ist sie dauerhaft und leitet nicht speicherbare Ergebnisse an ihre Dead-Letter-Queue weiter (gleich wie im REST-Server)
    @Test
    void genaiResultQueue_HasDeadLetterArguments() {
        Queue queue = config.genaiResultQueue(properties);

        assertEquals("paperless.genai.result.queue", queue.getName());
        assertTrue(queue.isDurable());
        assertEquals(Map.of("x-dead-letter-exchange", "paperless.dlx",
                "x-dead-letter-routing-key", "document.genai.result.dead"), queue.getArguments());
    }

    // GIVEN die konfigurierten RabbitMQ-Namen
    // WHEN die GenAI-Queue gebunden wird
    // THEN hängt sie mit dem Routing-Key der OCR-Ergebnisse am Dokument-Exchange (Kopie jedes OCR-Ergebnisses)
    @Test
    void genaiBinding_UsesOcrResultRoutingKey() {
        Queue queue = config.genaiQueue(properties);
        DirectExchange exchange = config.documentExchange(properties);

        Binding binding = config.genaiBinding(queue, exchange, properties);

        assertEquals("paperless.genai.queue", binding.getDestination());
        assertEquals("paperless.document.exchange", binding.getExchange());
        assertEquals("document.ocr.result", binding.getRoutingKey());
    }

    // GIVEN die konfigurierten RabbitMQ-Namen
    // WHEN die GenAI-Result-Queue gebunden wird
    // THEN hängt sie mit dem eigenen Routing-Key am Dokument-Exchange
    @Test
    void genaiResultBinding_UsesGenaiResultRoutingKey() {
        Queue queue = config.genaiResultQueue(properties);
        DirectExchange exchange = config.documentExchange(properties);

        Binding binding = config.genaiResultBinding(queue, exchange, properties);

        assertEquals("paperless.genai.result.queue", binding.getDestination());
        assertEquals("paperless.document.exchange", binding.getExchange());
        assertEquals("document.genai.result", binding.getRoutingKey());
    }

    // GIVEN die konfigurierten RabbitMQ-Namen
    // WHEN die beiden Dead-Letter-Queues gebunden werden
    // THEN hängen sie mit ihren Routing-Keys am Dead-Letter-Exchange
    @Test
    void deadLetterQueues_AreBoundToDeadLetterExchange() {
        DirectExchange exchange = config.deadLetterExchange(properties);

        Binding jobBinding = config.genaiDeadLetterBinding(
                config.genaiDeadLetterQueue(properties), exchange, properties);
        Binding resultBinding = config.genaiResultDeadLetterBinding(
                config.genaiResultDeadLetterQueue(properties), exchange, properties);

        assertEquals("paperless.dlx", jobBinding.getExchange());
        assertEquals("paperless.genai.dlq", jobBinding.getDestination());
        assertEquals("document.genai.dead", jobBinding.getRoutingKey());
        assertEquals("paperless.dlx", resultBinding.getExchange());
        assertEquals("paperless.genai.result.dlq", resultBinding.getDestination());
        assertEquals("document.genai.result.dead", resultBinding.getRoutingKey());
    }
}
