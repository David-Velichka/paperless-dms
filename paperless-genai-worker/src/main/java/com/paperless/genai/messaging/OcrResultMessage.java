package com.paperless.genai.messaging;

/**
 * OCR result event from the OCR worker. The OCR text is only set for COMPLETED.
 */
public record OcrResultMessage(
        Long documentId,
        OcrResultStatus status,
        String ocrText) {
}
