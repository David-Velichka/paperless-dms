package com.paperless.batch.file;

import com.paperless.batch.config.AccessLogImportProperties;
import com.paperless.batch.exception.AccessLogArchiveException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccessLogFileArchiverTest {

    @TempDir
    private Path tempDir;

    private AccessLogFileArchiver archiver() {
        return new AccessLogFileArchiver(new AccessLogImportProperties(
                "-", "Europe/Vienna", tempDir.resolve("input"), tempDir.resolve("archive"), "access-log-*.xml", 100));
    }

    // GIVEN eine Datei im Eingabeordner und ein noch nicht vorhandener Archivordner
    // WHEN die Datei archiviert wird
    // THEN liegt sie mit Zeitstempel-Präfix im Archivordner und nicht mehr im Eingabeordner
    @Test
    void archive_MovesFileWithPrefix() throws IOException {
        Files.createDirectories(tempDir.resolve("input"));
        Path file = Files.writeString(tempDir.resolve("input/access-log-1.xml"), "<accessLog/>");

        Path archived = archiver().archive(file);

        assertFalse(Files.exists(file));
        assertTrue(Files.exists(archived));
        assertTrue(archived.getFileName().toString().matches("\\d{8}-\\d{6}-access-log-1\\.xml"));
    }

    // GIVEN eine Datei, die nicht existiert
    // WHEN sie archiviert wird
    // THEN wird eine AccessLogArchiveException geworfen
    @Test
    void archive_MissingFile_ThrowsArchiveException() {
        Path missing = tempDir.resolve("input/missing.xml");

        assertThrows(AccessLogArchiveException.class, () -> archiver().archive(missing));
    }
}
