package com.paperless.batch.scheduling;

import com.paperless.batch.config.AccessLogImportProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(OutputCaptureExtension.class)
class AccessLogImportSchedulerTest {

    @TempDir
    private Path tempDir;

    private AccessLogImportScheduler schedulerFor(Path inputDir) {
        return new AccessLogImportScheduler(new AccessLogImportProperties(
                "-", "Europe/Vienna", inputDir, tempDir.resolve("archive"), "access-log-*.xml", 100));
    }

    // GIVEN der Eingabeordner existiert nicht
    // WHEN der Import ausgeführt wird
    // THEN wird nur eine Warnung geschrieben und keine Exception geworfen
    @Test
    void missingInputDir_LogsWarningWithoutException(CapturedOutput output) {
        AccessLogImportScheduler scheduler = schedulerFor(tempDir.resolve("missing"));

        assertDoesNotThrow(scheduler::importAccessLogs);

        assertTrue(output.getOut().contains("Input folder missing"));
    }

    // GIVEN ein Eingabeordner mit zwei passenden XML-Dateien, einer Textdatei und einem Unterordner
    // WHEN der Import ausgeführt wird
    // THEN werden nur die beiden passenden Dateien in Namensreihenfolge gefunden
    @Test
    void matchingFiles_AreFoundInNameOrder(CapturedOutput output) throws IOException {
        Files.writeString(tempDir.resolve("access-log-2026-12-18.xml"), "<accessLog/>");
        Files.writeString(tempDir.resolve("access-log-2026-12-17.xml"), "<accessLog/>");
        Files.writeString(tempDir.resolve("notes.txt"), "notes");
        Files.createDirectory(tempDir.resolve("access-log-folder.xml"));

        schedulerFor(tempDir).importAccessLogs();

        String out = output.getOut();
        assertTrue(out.contains("files=2"));
        assertFalse(out.contains("notes.txt"));
        assertFalse(out.contains("access-log-folder.xml"));
        int first = out.indexOf("fileName=access-log-2026-12-17.xml");
        int second = out.indexOf("fileName=access-log-2026-12-18.xml");
        assertTrue(first >= 0 && first < second);
    }
}
