package com.paperless.genai.service.impl;

import com.paperless.genai.exception.GenAiUnavailableException;
import com.paperless.genai.messaging.OcrResultMessage;
import com.paperless.genai.messaging.OcrResultStatus;
import com.paperless.genai.messaging.SummaryResultMessage;
import com.paperless.genai.messaging.SummaryResultStatus;
import com.paperless.genai.service.SummaryGenerator;
import com.paperless.genai.service.SummaryResultPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SummaryJobServiceImplTest {

    @Mock
    private SummaryGenerator summaryGenerator;

    @Mock
    private SummaryResultPublisher summaryResultPublisher;

    @InjectMocks
    private SummaryJobServiceImpl service;

    // GIVEN ein OCR-Ergebnis mit Text und ein Generator, der eine Zusammenfassung liefert
    // WHEN der Summary-Job verarbeitet wird
    // THEN wird ein COMPLETED-Ergebnis mit der Zusammenfassung veröffentlicht
    @Test
    void process_Success_PublishesCompleted() {
        when(summaryGenerator.summarize("Hello World")).thenReturn("A short summary.");

        service.process(new OcrResultMessage(5L, OcrResultStatus.COMPLETED, "Hello World"));

        verify(summaryResultPublisher).publish(
                new SummaryResultMessage(5L, SummaryResultStatus.COMPLETED, "A short summary."));
    }

    // GIVEN ein OCR-Ergebnis ohne Text
    // WHEN der Summary-Job verarbeitet wird
    // THEN wird FAILED veröffentlicht und der Generator nie aufgerufen
    @Test
    void process_BlankText_PublishesFailedWithoutCallingGenerator() {
        service.process(new OcrResultMessage(5L, OcrResultStatus.COMPLETED, "   "));

        verifyNoInteractions(summaryGenerator);
        verify(summaryResultPublisher).publish(new SummaryResultMessage(5L, SummaryResultStatus.FAILED, null));
    }

    // GIVEN ein OCR-Ergebnis mit null als Text
    // WHEN der Summary-Job verarbeitet wird
    // THEN wird FAILED veröffentlicht und der Generator nie aufgerufen
    @Test
    void process_NullText_PublishesFailedWithoutCallingGenerator() {
        service.process(new OcrResultMessage(5L, OcrResultStatus.COMPLETED, null));

        verifyNoInteractions(summaryGenerator);
        verify(summaryResultPublisher).publish(new SummaryResultMessage(5L, SummaryResultStatus.FAILED, null));
    }

    // GIVEN ein Generator, der eine Ausnahme wirft
    // WHEN der Summary-Job verarbeitet wird
    // THEN wird FAILED ohne Zusammenfassung veröffentlicht und die Ausnahme nicht weitergegeben
    @Test
    void process_GeneratorFails_PublishesFailed() {
        when(summaryGenerator.summarize("Hello World"))
                .thenThrow(new GenAiUnavailableException("Gemini call failed httpStatus=503", null));

        service.process(new OcrResultMessage(5L, OcrResultStatus.COMPLETED, "Hello World"));

        verify(summaryResultPublisher).publish(new SummaryResultMessage(5L, SummaryResultStatus.FAILED, null));
    }

    // GIVEN ein Publisher, der beim Senden des Ergebnisses fehlschlägt
    // WHEN der Summary-Job verarbeitet wird
    // THEN wird die Ausnahme weitergegeben (der Listener-Retry übernimmt)
    @Test
    void process_PublisherFails_ExceptionPropagates() {
        when(summaryGenerator.summarize("Hello World")).thenReturn("A short summary.");
        doThrow(new IllegalStateException("broker down")).when(summaryResultPublisher).publish(any());

        OcrResultMessage message = new OcrResultMessage(5L, OcrResultStatus.COMPLETED, "Hello World");

        assertThrows(IllegalStateException.class, () -> service.process(message));
        verify(summaryResultPublisher, never()).publish(
                new SummaryResultMessage(5L, SummaryResultStatus.FAILED, null));
    }
}
