package com.paperless.batch.mapper;

import com.paperless.batch.dal.entity.AccessAction;
import com.paperless.batch.dal.entity.DocumentAccessEntity;
import com.paperless.batch.xml.AccessLogEntry;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DocumentAccessMapperTest {

    private final DocumentAccessMapper mapper = Mappers.getMapper(DocumentAccessMapper.class);

    // GIVEN ein Eintrag mit Zeitstempel und Zeitzonen-Offset und ein Dateiname
    // WHEN der Eintrag in eine Entity abgebildet wird
    // THEN sind alle Felder umgewandelt und id und Importzeitpunkt nicht gesetzt
    @Test
    void toEntity_MapsAllFields() {
        AccessLogEntry entry = new AccessLogEntry("3", "alice", "DOWNLOAD", "2026-12-17T08:15:30+01:00");

        DocumentAccessEntity entity = mapper.toEntity(entry, "access-log.xml");

        assertEquals(3L, entity.getDocumentId());
        assertEquals("alice", entity.getUserName());
        assertEquals(AccessAction.DOWNLOAD, entity.getAction());
        assertEquals(Instant.parse("2026-12-17T07:15:30Z"), entity.getAccessedAt());
        assertEquals("access-log.xml", entity.getSourceFile());
        assertNull(entity.getId());
        assertNull(entity.getImportedAt());
    }
}
