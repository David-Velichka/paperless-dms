package com.paperless.genai.service;

import com.paperless.genai.messaging.OcrResultMessage;

/**
 * Creates the summary for a finished OCR job and reports the result back to paperless-rest.
 */
public interface SummaryJobService {

    void process(OcrResultMessage message);
}
