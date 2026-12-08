package com.paperless.rest.messaging;

/**
 * Result event received from the GenAI worker. The summary is only set for COMPLETED.
 */
public record SummaryResultMessage(
        Long documentId,
        SummaryResultStatus status,
        String summary) {
}
