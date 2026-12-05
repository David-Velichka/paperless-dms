package com.paperless.genai.messaging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consumes the OCR result events from the GenAI queue and starts a summary job for every finished OCR.
 */
@Component
@Slf4j
public class SummaryJobListener {

    @RabbitListener(queues = "${paperless.rabbitmq.genai-queue}")
    public void receiveOcrResult(OcrResultMessage message) {
        if (message == null || message.documentId() == null || message.status() == null) {
            // The message is not logged, it can hold the whole OCR text
            log.warn("Rejected invalid OCR result event without document id or status");
            // Do not requeue, otherwise the broken message would be redelivered endlessly
            throw new AmqpRejectAndDontRequeueException("OCR result event without document id or status");
        }

        if (message.status() == OcrResultStatus.STARTED) {
            // The OCR start event reaches this queue too, there is nothing to summarize yet
            return;
        }

        int textLength = message.ocrText() == null ? 0 : message.ocrText().length();
        log.info("Summary job received documentId={} textLength={}", message.documentId(), textLength);
    }
}
