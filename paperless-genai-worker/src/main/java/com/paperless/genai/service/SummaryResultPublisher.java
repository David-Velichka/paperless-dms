package com.paperless.genai.service;

import com.paperless.genai.messaging.SummaryResultMessage;

/**
 * Reports the result of a summary job back to paperless-rest.
 * The worker has no database access, the REST server stores the summary itself.
 */
public interface SummaryResultPublisher {

    void publish(SummaryResultMessage message);
}
