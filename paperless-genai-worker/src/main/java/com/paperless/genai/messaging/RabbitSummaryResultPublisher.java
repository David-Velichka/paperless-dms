package com.paperless.genai.messaging;

import com.paperless.genai.config.RabbitMqProperties;
import com.paperless.genai.service.SummaryResultPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes summary result events to the result queue of paperless-rest.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RabbitSummaryResultPublisher implements SummaryResultPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final RabbitMqProperties rabbitMqProperties;

    @Override
    public void publish(SummaryResultMessage message) {
        // A failure propagates, so the summary job is retried by the listener
        rabbitTemplate.convertAndSend(rabbitMqProperties.exchange(), rabbitMqProperties.genaiResultRoutingKey(), message);
        log.info("Summary result sent documentId={} status={}", message.documentId(), message.status());
    }
}
