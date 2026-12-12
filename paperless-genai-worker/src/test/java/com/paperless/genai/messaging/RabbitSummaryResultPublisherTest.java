package com.paperless.genai.messaging;

import com.paperless.genai.config.RabbitMqProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RabbitSummaryResultPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private RabbitMqProperties rabbitMqProperties;

    @InjectMocks
    private RabbitSummaryResultPublisher publisher;

    // GIVEN ein Summary-Ergebnis und die konfigurierten RabbitMQ-Namen
    // WHEN das Ergebnis veröffentlicht wird
    // THEN wird es mit dem Result-Routing-Key an den Dokument-Exchange gesendet
    @Test
    void publish_SendsToResultRoutingKey() {
        when(rabbitMqProperties.exchange()).thenReturn("paperless.document.exchange");
        when(rabbitMqProperties.genaiResultRoutingKey()).thenReturn("document.genai.result");
        SummaryResultMessage message = new SummaryResultMessage(7L, SummaryResultStatus.COMPLETED, "Summary");

        publisher.publish(message);

        verify(rabbitTemplate).convertAndSend("paperless.document.exchange", "document.genai.result", message);
    }
}
