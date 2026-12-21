package com.paperless.batch.processing;

import com.paperless.batch.dal.entity.AccessAction;
import com.paperless.batch.dal.entity.DocumentAccessEntity;
import com.paperless.batch.mapper.DocumentAccessMapper;
import com.paperless.batch.xml.AccessLogEntry;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(OutputCaptureExtension.class)
class AccessLogEntryProcessorTest {

    private static final String TIME = "2026-12-17T08:15:30Z";

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private final DocumentAccessMapper mapper = Mappers.getMapper(DocumentAccessMapper.class);
    private final AccessLogEntryProcessor processor = new AccessLogEntryProcessor(validator, mapper, "access-log.xml");

    // GIVEN ein gültiger Eintrag
    // WHEN der Eintrag verarbeitet wird
    // THEN entsteht eine Entity mit allen Feldern
    @Test
    void validEntry_IsMapped() {
        DocumentAccessEntity entity = processor.process(new AccessLogEntry("1", "alice", "VIEW", TIME));

        assertEquals(1L, entity.getDocumentId());
        assertEquals("alice", entity.getUserName());
        assertEquals(AccessAction.VIEW, entity.getAction());
        assertEquals("access-log.xml", entity.getSourceFile());
    }

    // GIVEN Einträge mit fehlender oder ungültiger Dokument-ID
    // WHEN die Einträge verarbeitet werden
    // THEN werden sie übersprungen
    @Test
    void invalidDocumentId_IsSkipped() {
        assertNull(processor.process(new AccessLogEntry(null, "alice", "VIEW", TIME)));
        assertNull(processor.process(new AccessLogEntry("abc", "alice", "VIEW", TIME)));
        assertNull(processor.process(new AccessLogEntry("0", "alice", "VIEW", TIME)));
    }

    // GIVEN eine Dokument-ID außerhalb des Long-Bereichs
    // WHEN der Eintrag verarbeitet wird
    // THEN wird er übersprungen, weil die Umwandlung scheitert
    @Test
    void documentIdBeyondLong_IsSkipped() {
        assertNull(processor.process(new AccessLogEntry("99999999999999999999", "alice", "VIEW", TIME)));
    }

    // GIVEN Einträge mit unbekannter Aktion, zu langem Benutzernamen und Zeit ohne Offset
    // WHEN die Einträge verarbeitet werden
    // THEN werden sie übersprungen
    @Test
    void invalidActionUserOrTime_IsSkipped() {
        assertNull(processor.process(new AccessLogEntry("1", "alice", "DELETE", TIME)));
        assertNull(processor.process(new AccessLogEntry("1", "a".repeat(101), "VIEW", TIME)));
        assertNull(processor.process(new AccessLogEntry("1", "alice", "VIEW", "2026-12-17T08:15:30")));
    }

    // GIVEN ein Eintrag mit passendem Muster, aber ungültigem Datum
    // WHEN der Eintrag verarbeitet wird
    // THEN wird er übersprungen, weil die Zeit nicht gelesen werden kann
    @Test
    void unparsableTime_IsSkipped() {
        assertNull(processor.process(new AccessLogEntry("1", "alice", "VIEW", "not-a-timeZ")));
    }

    // GIVEN ein ungültiger Eintrag mit einem Benutzernamen
    // WHEN der Eintrag verarbeitet wird
    // THEN steht nur der Feldname im Log und nicht der Benutzername
    @Test
    void skippedEntry_LogsFieldNamesOnly(CapturedOutput output) {
        processor.process(new AccessLogEntry(null, "alice", "VIEW", TIME));

        assertTrue(output.getOut().contains("fields=[documentId]"));
        assertFalse(output.getOut().contains("alice"));
    }
}
