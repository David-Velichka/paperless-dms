package com.paperless.rest.messaging;

import com.paperless.rest.service.DocumentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class SummaryResultListenerTest {

    @Mock
    private DocumentService documentService;

    @InjectMocks
    private SummaryResultListener listener;

    // GIVEN ein COMPLETED-Event mit Zusammenfassung
    // WHEN der Listener die Nachricht empfängt
    // THEN wird completeSummary mit dem Text im Service aufgerufen
    @Test
    void receiveSummaryResult_WithCompleted_CallsCompleteSummary() {
        listener.receiveSummaryResult(new SummaryResultMessage(1L, SummaryResultStatus.COMPLETED, "A summary"));

        verify(documentService).completeSummary(1L, "A summary");
        verifyNoMoreInteractions(documentService);
    }

    // GIVEN ein COMPLETED-Event mit leerer Zusammenfassung
    // WHEN der Listener die Nachricht empfängt
    // THEN wird markSummaryFailed aufgerufen, damit das Dokument nicht in SUMMARIZING hängen bleibt
    @Test
    void receiveSummaryResult_WithCompletedAndBlankSummary_CallsMarkSummaryFailed() {
        listener.receiveSummaryResult(new SummaryResultMessage(1L, SummaryResultStatus.COMPLETED, "  "));

        verify(documentService).markSummaryFailed(1L);
        verifyNoMoreInteractions(documentService);
    }

    // GIVEN ein FAILED-Event
    // WHEN der Listener die Nachricht empfängt
    // THEN wird markSummaryFailed im Service aufgerufen
    @Test
    void receiveSummaryResult_WithFailed_CallsMarkSummaryFailed() {
        listener.receiveSummaryResult(new SummaryResultMessage(1L, SummaryResultStatus.FAILED, null));

        verify(documentService).markSummaryFailed(1L);
        verifyNoMoreInteractions(documentService);
    }

    // GIVEN ein Event ohne Dokument-ID
    // WHEN der Listener die Nachricht empfängt
    // THEN wird die Nachricht abgelehnt und nicht erneut in die Queue gestellt
    @Test
    void receiveSummaryResult_WithoutDocumentId_RejectsWithoutRequeue() {
        SummaryResultMessage message = new SummaryResultMessage(null, SummaryResultStatus.COMPLETED, "A summary");

        assertThrows(AmqpRejectAndDontRequeueException.class, () -> listener.receiveSummaryResult(message));

        verifyNoInteractions(documentService);
    }

    // GIVEN ein Event ohne Status
    // WHEN der Listener die Nachricht empfängt
    // THEN wird die Nachricht abgelehnt und nicht erneut in die Queue gestellt
    @Test
    void receiveSummaryResult_WithoutStatus_RejectsWithoutRequeue() {
        SummaryResultMessage message = new SummaryResultMessage(1L, null, null);

        assertThrows(AmqpRejectAndDontRequeueException.class, () -> listener.receiveSummaryResult(message));

        verifyNoInteractions(documentService);
    }

    // GIVEN eine leere Nachricht (null)
    // WHEN der Listener die Nachricht empfängt
    // THEN wird die Nachricht abgelehnt und nicht erneut in die Queue gestellt
    @Test
    void receiveSummaryResult_WithNullMessage_RejectsWithoutRequeue() {
        assertThrows(AmqpRejectAndDontRequeueException.class, () -> listener.receiveSummaryResult(null));

        verifyNoInteractions(documentService);
    }
}
