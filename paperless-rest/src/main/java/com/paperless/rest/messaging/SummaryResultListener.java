package com.paperless.rest.messaging;

import com.paperless.rest.service.DocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consumes the result events of the GenAI worker and stores the summary.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SummaryResultListener {

    private final DocumentService documentService;

    @RabbitListener(queues = "${paperless.rabbitmq.genai-result-queue}")
    public void receiveSummaryResult(SummaryResultMessage message) {
        if (message == null || message.documentId() == null || message.status() == null) {
            // The message itself is not logged, it can contain the whole summary
            log.warn("Rejected invalid summary result without document id or status");
            throw new AmqpRejectAndDontRequeueException("Summary result without document id or status");
        }

        log.info("Received summary result documentId={} status={}", message.documentId(), message.status());

        switch (message.status()) {
            case COMPLETED -> {
                if (message.summary() == null || message.summary().isBlank()) {
                    // A document must not stay in SUMMARIZING because of an empty summary
                    log.warn("Summary result without summary documentId={}", message.documentId());
                    documentService.markSummaryFailed(message.documentId());
                } else {
                    documentService.completeSummary(message.documentId(), message.summary());
                }
            }
            case FAILED -> documentService.markSummaryFailed(message.documentId());
        }
    }
}
