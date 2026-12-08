package com.paperless.rest.messaging;

/**
 * Outcome of a summary job reported by the GenAI worker.
 */
public enum SummaryResultStatus {
    COMPLETED,
    FAILED
}
