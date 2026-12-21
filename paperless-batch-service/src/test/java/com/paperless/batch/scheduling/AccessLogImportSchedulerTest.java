package com.paperless.batch.scheduling;

import com.paperless.batch.config.AccessLogImportProperties;
import com.paperless.batch.exception.AccessLogArchiveException;
import com.paperless.batch.file.AccessLogFileArchiver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class AccessLogImportSchedulerTest {

    @TempDir
    private Path tempDir;

    @Mock
    private JobOperator jobOperator;
    @Mock
    private JobRepository jobRepository;
    @Mock
    private Job accessLogImportJob;
    @Mock
    private AccessLogFileArchiver archiver;

    private AccessLogImportScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = schedulerFor(tempDir);
    }

    private AccessLogImportScheduler schedulerFor(Path inputDir) {
        return new AccessLogImportScheduler(new AccessLogImportProperties(
                "-", "Europe/Vienna", inputDir, tempDir.resolve("archive"), "access-log-*.xml", 100),
                jobOperator, jobRepository, accessLogImportJob, archiver);
    }

    private JobExecution completedExecution() {
        StepExecution step = mock(StepExecution.class);
        when(step.getStepName()).thenReturn("importAccessLogStep");
        when(step.getReadCount()).thenReturn(10L);
        when(step.getWriteCount()).thenReturn(8L);
        when(step.getFilterCount()).thenReturn(2L);
        JobExecution execution = mock(JobExecution.class);
        when(execution.getStatus()).thenReturn(BatchStatus.COMPLETED);
        when(execution.getStepExecutions()).thenReturn(List.of(step));
        return execution;
    }

    private JobExecution failedExecution() {
        JobExecution execution = mock(JobExecution.class);
        when(execution.getStatus()).thenReturn(BatchStatus.FAILED);
        when(execution.getAllFailureExceptions()).thenReturn(List.of(new IllegalStateException("broken xml")));
        return execution;
    }

    private Path writeFile(String name) throws IOException {
        return Files.writeString(tempDir.resolve(name), "<accessLog/>");
    }

    // GIVEN der Eingabeordner existiert nicht
    // WHEN der Import ausgeführt wird
    // THEN wird nur eine Warnung geschrieben und keine Exception geworfen
    @Test
    void missingInputDir_LogsWarningWithoutException(CapturedOutput output) {
        AccessLogImportScheduler missing = schedulerFor(tempDir.resolve("missing"));

        assertDoesNotThrow(missing::importAccessLogs);

        assertTrue(output.getOut().contains("Input folder missing"));
    }

    // GIVEN ein Eingabeordner mit zwei passenden XML-Dateien, einer Textdatei und einem Unterordner
    // WHEN der Import ausgeführt wird
    // THEN wird der Job nur für die beiden passenden Dateien in Namensreihenfolge gestartet
    @Test
    void matchingFiles_AreImportedInNameOrder(CapturedOutput output) throws Exception {
        writeFile("access-log-2026-12-18.xml");
        writeFile("access-log-2026-12-17.xml");
        writeFile("notes.txt");
        Files.createDirectory(tempDir.resolve("access-log-folder.xml"));
        JobExecution execution = completedExecution();
        when(jobOperator.start(eq(accessLogImportJob), any(JobParameters.class))).thenReturn(execution);

        scheduler.importAccessLogs();

        verify(jobOperator, times(2)).start(eq(accessLogImportJob), any(JobParameters.class));
        String out = output.getOut();
        assertTrue(out.contains("files=2"));
        int first = out.indexOf("fileName=access-log-2026-12-17.xml");
        int second = out.indexOf("fileName=access-log-2026-12-18.xml");
        assertTrue(first >= 0 && first < second);
    }

    // GIVEN eine Datei, deren Job erfolgreich abgeschlossen wird
    // WHEN der Import ausgeführt wird
    // THEN steht eine Zeile mit den Zählern im Log und die Datei wird vom Scheduler nicht archiviert
    @Test
    void completedJob_LogsCounts(CapturedOutput output) throws Exception {
        writeFile("access-log-1.xml");
        JobExecution execution = completedExecution();
        when(jobOperator.start(eq(accessLogImportJob), any(JobParameters.class))).thenReturn(execution);

        scheduler.importAccessLogs();

        assertTrue(output.getOut().contains(
                "Access log file imported fileName=access-log-1.xml read=10 written=8 skipped=2"));
        verify(archiver, never()).archive(any());
    }

    // GIVEN eine Datei, deren Job fehlschlägt
    // WHEN der Import ausgeführt wird
    // THEN wird ein Fehler geloggt und die Datei bleibt im Eingabeordner
    @Test
    void failedJob_LogsErrorAndKeepsFile(CapturedOutput output) throws Exception {
        Path file = writeFile("access-log-1.xml");
        JobExecution execution = failedExecution();
        when(jobOperator.start(eq(accessLogImportJob), any(JobParameters.class))).thenReturn(execution);

        scheduler.importAccessLogs();

        assertTrue(output.getOut().contains("Access log import failed fileName=access-log-1.xml"));
        assertTrue(Files.exists(file));
        verify(archiver, never()).archive(any());
    }

    // GIVEN eine Datei, deren Inhalt schon importiert wurde
    // WHEN der Import ausgeführt wird
    // THEN wird gewarnt und die Datei archiviert
    @Test
    void alreadyComplete_WarnsAndArchives(CapturedOutput output) throws Exception {
        Path file = writeFile("access-log-1.xml");
        when(jobOperator.start(eq(accessLogImportJob), any(JobParameters.class)))
                .thenThrow(new JobInstanceAlreadyCompleteException("done"));

        scheduler.importAccessLogs();

        assertTrue(output.getOut().contains("Access log file already imported fileName=access-log-1.xml"));
        verify(archiver).archive(file);
    }

    // GIVEN zwei Dateien, wobei die erste schon importiert ist und ihre Archivierung fehlschlägt
    // WHEN der Import ausgeführt wird
    // THEN wird der Archivierungsfehler geloggt, die zweite Datei trotzdem gestartet und keine Exception geworfen
    @Test
    void archiveFails_LogsErrorAndContinues(CapturedOutput output) throws Exception {
        Path first = writeFile("access-log-1.xml");
        writeFile("access-log-2.xml");
        JobExecution execution = completedExecution();
        when(jobOperator.start(eq(accessLogImportJob), any(JobParameters.class)))
                .thenThrow(new JobInstanceAlreadyCompleteException("done"))
                .thenReturn(execution);
        doThrow(new AccessLogArchiveException("disk full", new IOException("disk full")))
                .when(archiver).archive(first);

        assertDoesNotThrow(scheduler::importAccessLogs);

        verify(jobOperator, times(2)).start(eq(accessLogImportJob), any(JobParameters.class));
        assertTrue(output.getOut().contains("Access log file could not be archived fileName=access-log-1.xml"));
        assertTrue(output.getOut().contains("Access log file imported fileName=access-log-2.xml"));
    }

    // GIVEN eine Datei mit einer Ausführung, die von einem gestoppten Container übrig blieb
    // WHEN der Import ausgeführt wird
    // THEN wird die Ausführung wiederhergestellt und der Job erneut gestartet
    @Test
    void alreadyRunning_RecoversAndStartsAgain(CapturedOutput output) throws Exception {
        writeFile("access-log-1.xml");
        JobExecution interrupted = mock(JobExecution.class);
        JobExecution execution = completedExecution();
        when(jobOperator.start(eq(accessLogImportJob), any(JobParameters.class)))
                .thenThrow(new JobExecutionAlreadyRunningException("running"))
                .thenReturn(execution);
        when(jobRepository.getLastJobExecution(eq("accessLogImportJob"), any(JobParameters.class)))
                .thenReturn(interrupted);

        scheduler.importAccessLogs();

        verify(jobOperator).recover(interrupted);
        verify(jobOperator, times(2)).start(eq(accessLogImportJob), any(JobParameters.class));
        assertTrue(output.getOut().contains("Interrupted import recovered fileName=access-log-1.xml"));
        assertTrue(output.getOut().contains("Access log file imported"));
    }

    // GIVEN zwei Dateien, wobei der Start der ersten mit einer Exception scheitert
    // WHEN der Import ausgeführt wird
    // THEN bleibt die erste Datei liegen und die zweite wird trotzdem importiert
    @Test
    void otherException_KeepsFileAndContinues(CapturedOutput output) throws Exception {
        Path first = writeFile("access-log-1.xml");
        writeFile("access-log-2.xml");
        JobExecution execution = completedExecution();
        when(jobOperator.start(eq(accessLogImportJob), any(JobParameters.class)))
                .thenThrow(new IllegalStateException("database down"))
                .thenReturn(execution);

        scheduler.importAccessLogs();

        assertTrue(Files.exists(first));
        assertTrue(output.getOut().contains("Access log import failed fileName=access-log-1.xml"));
        assertTrue(output.getOut().contains("Access log file imported fileName=access-log-2.xml"));
        assertFalse(output.getOut().contains("fileName=access-log-2.xml failed"));
        verify(archiver, never()).archive(any());
    }
}
