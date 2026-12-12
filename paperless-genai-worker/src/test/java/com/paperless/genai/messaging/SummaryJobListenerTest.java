package com.paperless.genai.messaging;

import com.paperless.genai.service.SummaryJobService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SummaryJobListenerTest {

    @Mock
    private SummaryJobService summaryJobService;

    @InjectMocks
    private SummaryJobListener listener;

    // GIVEN ein OCR-Ergebnis ohne Dokument-ID
    // WHEN der Listener die Nachricht verarbeitet
    // THEN wird sie ohne Requeue abgelehnt (landet in der Dead-Letter-Queue)
    @Test
    void receiveOcrResult_WithoutDocumentId_IsRejected() {
        OcrResultMessage message = new OcrResultMessage(null, OcrResultStatus.COMPLETED, "text");

        assertThrows(AmqpRejectAndDontRequeueException.class, () -> listener.receiveOcrResult(message));
    }

    // GIVEN ein OCR-Ergebnis ohne Status
    // WHEN der Listener die Nachricht verarbeitet
    // THEN wird sie ohne Requeue abgelehnt (landet in der Dead-Letter-Queue)
    @Test
    void receiveOcrResult_WithoutStatus_IsRejected() {
        OcrResultMessage message = new OcrResultMessage(1L, null, "text");

        assertThrows(AmqpRejectAndDontRequeueException.class, () -> listener.receiveOcrResult(message));
    }

    // GIVEN eine leere Nachricht (null)
    // WHEN der Listener die Nachricht verarbeitet
    // THEN wird sie ohne Requeue abgelehnt
    @Test
    void receiveOcrResult_NullMessage_IsRejected() {
        assertThrows(AmqpRejectAndDontRequeueException.class, () -> listener.receiveOcrResult(null));
    }

    // GIVEN ein OCR-Ergebnis mit Status STARTED
    // WHEN der Listener die Nachricht verarbeitet
    // THEN wird sie ohne Fehler ignoriert und kein Summary-Job gestartet
    @Test
    void receiveOcrResult_Started_IsIgnored() {
        OcrResultMessage message = new OcrResultMessage(1L, OcrResultStatus.STARTED, null);

        assertDoesNotThrow(() -> listener.receiveOcrResult(message));

        verify(summaryJobService, never()).process(message);
    }

    // GIVEN ein OCR-Ergebnis mit Status COMPLETED und Text
    // WHEN der Listener die Nachricht verarbeitet
    // THEN wird der Summary-Job gestartet
    @Test
    void receiveOcrResult_Completed_StartsSummaryJob() {
        OcrResultMessage message = new OcrResultMessage(1L, OcrResultStatus.COMPLETED, "Hello World");

        listener.receiveOcrResult(message);

        verify(summaryJobService).process(message);
    }

    // GIVEN ein OCR-Ergebnis mit Status COMPLETED ohne Text
    // WHEN der Listener die Nachricht verarbeitet
    // THEN wird sie ohne Fehler angenommen (Textlänge 0)
    @Test
    void receiveOcrResult_CompletedWithoutText_IsAccepted() {
        OcrResultMessage message = new OcrResultMessage(1L, OcrResultStatus.COMPLETED, null);

        assertDoesNotThrow(() -> listener.receiveOcrResult(message));
    }
}
