package com.paperless.genai.service.impl;

import com.paperless.genai.messaging.OcrResultMessage;
import com.paperless.genai.messaging.SummaryResultMessage;
import com.paperless.genai.messaging.SummaryResultStatus;
import com.paperless.genai.service.SummaryGenerator;
import com.paperless.genai.service.SummaryJobService;
import com.paperless.genai.service.SummaryResultPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Summarizes the OCR text of a document and publishes the outcome.
 * Every failure of the Gemini call ends as a FAILED result, so no document waits for a summary that never comes.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SummaryJobServiceImpl implements SummaryJobService {

    private final SummaryGenerator summaryGenerator;
    private final SummaryResultPublisher summaryResultPublisher;

    @Override
    public void process(OcrResultMessage message) {
        Long documentId = message.documentId();
        String text = message.ocrText();

        if (text == null || text.isBlank()) {
            log.warn("No text to summarize documentId={}", documentId);
            summaryResultPublisher.publish(new SummaryResultMessage(documentId, SummaryResultStatus.FAILED, null));
            return;
        }

        String summary;
        try {
            summary = summaryGenerator.summarize(text);
        } catch (RuntimeException e) {
            log.error("Summary failed documentId={} reason={}", documentId, e.getClass().getSimpleName(), e);
            summaryResultPublisher.publish(new SummaryResultMessage(documentId, SummaryResultStatus.FAILED, null));
            return;
        }

        // Outside the try: a broker failure goes to the listener retry
        summaryResultPublisher.publish(new SummaryResultMessage(documentId, SummaryResultStatus.COMPLETED, summary));
        log.info("Summary job processed documentId={} summaryLength={}", documentId, summary.length());
    }
}
