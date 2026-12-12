package com.paperless.genai.messaging;

/**
 * Summary result event for paperless-rest. The summary is only set for COMPLETED.
 */
public record SummaryResultMessage(
        Long documentId,
        SummaryResultStatus status,
        String summary) {
}
