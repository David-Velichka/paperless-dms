package com.paperless.batch;

import com.paperless.batch.dal.repository.DocumentAccessRepository;
import com.paperless.batch.scheduling.AccessLogImportScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
@SpringBootTest
@Testcontainers
class AccessLogImportJobIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @TempDir
    static Path inputDir;

    @TempDir
    static Path archiveDir;

    @DynamicPropertySource
    static void folders(DynamicPropertyRegistry registry) {
        registry.add("paperless.batch.input-dir", () -> inputDir.toString());
        registry.add("paperless.batch.archive-dir", () -> archiveDir.toString());
    }

    @Autowired
    private AccessLogImportScheduler scheduler;
    @Autowired
    private DocumentAccessRepository repository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    // The job repository remembers the hashes of imported files, so every case starts with empty tables
    @BeforeEach
    void cleanTablesAndFolders() throws IOException {
        jdbcTemplate.execute("truncate table document_accesses, batch_job_instance, batch_job_execution, "
                + "batch_job_execution_params, batch_job_execution_context, batch_step_execution, "
                + "batch_step_execution_context restart identity cascade");
        for (Path folder : new Path[]{inputDir, archiveDir}) {
            try (Stream<Path> files = Files.list(folder)) {
                for (Path file : files.toList()) {
                    Files.delete(file);
                }
            }
        }
    }

    private void copySample(String sampleName, String targetName) throws IOException {
        Files.copy(Path.of("..", "tests", "sample-access-logs", sampleName), inputDir.resolve(targetName),
                StandardCopyOption.REPLACE_EXISTING);
    }

    private long archivedFiles() throws IOException {
        try (Stream<Path> files = Files.list(archiveDir)) {
            return files.count();
        }
    }

    private long inputFiles() throws IOException {
        try (Stream<Path> files = Files.list(inputDir)) {
            return files.count();
        }
    }

    // GIVEN die erste Beispieldatei mit zehn gültigen Einträgen im Eingabeordner
    // WHEN der Import ausgeführt wird
    // THEN stehen zehn Zeilen mit Quelldatei in der Tabelle, der Eingabeordner ist leer und das Archiv enthält die Datei mit Präfix
    @Test
    void firstSample_ImportsRowsAndArchivesFile() throws IOException {
        copySample("access-log-2026-12-17.xml", "access-log-2026-12-17.xml");

        scheduler.importAccessLogs();

        assertEquals(10, repository.count());
        assertEquals(10, repository.countBySourceFile("access-log-2026-12-17.xml"));
        assertEquals(0, inputFiles());
        try (Stream<Path> files = Files.list(archiveDir)) {
            assertTrue(files.anyMatch(f -> f.getFileName().toString().matches("\\d{8}-\\d{6}-access-log-2026-12-17\\.xml")));
        }
    }

    // GIVEN ein bereits importierter Inhalt, der unter anderem Namen erneut im Eingabeordner liegt
    // WHEN der Import erneut ausgeführt wird
    // THEN kommen keine Zeilen hinzu und die Datei wird archiviert
    @Test
    void sameContentAgain_AddsNoRowsAndIsArchived() throws IOException {
        copySample("access-log-2026-12-17.xml", "access-log-2026-12-17.xml");
        scheduler.importAccessLogs();
        copySample("access-log-2026-12-17.xml", "access-log-copy.xml");

        scheduler.importAccessLogs();

        assertEquals(10, repository.count());
        assertEquals(0, inputFiles());
        assertEquals(2, archivedFiles());
    }

    // GIVEN die zweite Beispieldatei mit acht gültigen und zwei ungültigen Einträgen
    // WHEN der Import ausgeführt wird
    // THEN werden acht Zeilen gespeichert und zwei Einträge als übersprungen gezählt
    @Test
    void secondSample_SkipsInvalidEntries() throws IOException {
        copySample("access-log-2026-12-18.xml", "access-log-2026-12-18.xml");

        scheduler.importAccessLogs();

        assertEquals(8, repository.count());
        Long skipped = jdbcTemplate.queryForObject(
                "select filter_count from batch_step_execution where step_name = 'importAccessLogStep' "
                        + "order by step_execution_id desc limit 1", Long.class);
        assertEquals(2L, skipped);
    }

    // GIVEN eine Datei mit kaputtem XML
    // WHEN der Import zweimal ausgeführt wird
    // THEN schlägt der Job beide Male fehl, die Datei bleibt im Eingabeordner und der Scheduler wirft keine Exception
    @Test
    void brokenXml_FailsAndKeepsFile() throws IOException {
        Files.writeString(inputDir.resolve("access-log-broken.xml"), "<accessLog><access><documentId>1</accessLog>");

        assertDoesNotThrow(scheduler::importAccessLogs);
        assertDoesNotThrow(scheduler::importAccessLogs);

        assertEquals(1, inputFiles());
        assertEquals(0, archivedFiles());
        Long failed = jdbcTemplate.queryForObject(
                "select count(*) from batch_job_execution where status = 'FAILED'", Long.class);
        assertTrue(failed >= 2);
    }
}
