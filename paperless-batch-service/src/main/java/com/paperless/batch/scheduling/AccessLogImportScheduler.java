package com.paperless.batch.scheduling;

import com.paperless.batch.config.AccessLogImportJobConfig;
import com.paperless.batch.config.AccessLogImportProperties;
import com.paperless.batch.exception.AccessLogArchiveException;
import com.paperless.batch.file.AccessLogFileArchiver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class AccessLogImportScheduler {

    private final AccessLogImportProperties properties;
    private final JobOperator jobOperator;
    private final JobRepository jobRepository;
    private final Job accessLogImportJob;
    private final AccessLogFileArchiver archiver;

    @Scheduled(cron = "${paperless.batch.cron}", zone = "${paperless.batch.zone}")
    public void importAccessLogs() throws IOException {
        Path inputDir = properties.inputDir();
        if (!Files.isDirectory(inputDir)) {
            log.warn("Input folder missing inputDir={}", inputDir);
            return;
        }

        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(inputDir, properties.filePattern())) {
            for (Path file : stream) {
                if (Files.isRegularFile(file)) {
                    files.add(file);
                }
            }
        }
        files.sort(Comparator.comparing(file -> file.getFileName().toString()));

        log.info("Access log import started files={}", files.size());
        for (Path file : files) {
            importFile(file);
        }
    }

    // One file never stops the others: every failure is logged and the file stays in the input folder
    private void importFile(Path file) {
        String fileName = file.getFileName().toString();
        String hash = "";
        try {
            hash = sha256(file);
            JobParameters parameters = new JobParametersBuilder()
                    .addString("fileHash", hash)
                    .addString("fileName", fileName, false)
                    .toJobParameters();
            logResult(fileName, startJob(fileName, parameters));
        } catch (JobInstanceAlreadyCompleteException e) {
            log.warn("Access log file already imported fileName={} sha256={}", fileName, hash);
            try {
                archiver.archive(file);
            } catch (AccessLogArchiveException archiveException) {
                log.error("Access log file could not be archived fileName={}", fileName, archiveException);
            }
        } catch (Exception e) {
            log.error("Access log import failed fileName={}", fileName, e);
        }
    }

    private JobExecution startJob(String fileName, JobParameters parameters) throws Exception {
        try {
            return jobOperator.start(accessLogImportJob, parameters);
        } catch (JobExecutionAlreadyRunningException e) {
            // A running execution can only be left over from a stopped container (one file at a time, one instance)
            log.warn("Interrupted import recovered fileName={}", fileName);
            JobExecution interrupted = jobRepository.getLastJobExecution(AccessLogImportJobConfig.JOB_NAME, parameters);
            jobOperator.recover(interrupted);
            return jobOperator.start(accessLogImportJob, parameters);
        }
    }

    private void logResult(String fileName, JobExecution execution) {
        if (execution.getStatus() == BatchStatus.COMPLETED) {
            StepExecution step = execution.getStepExecutions().stream()
                    .filter(s -> AccessLogImportJobConfig.IMPORT_STEP_NAME.equals(s.getStepName()))
                    .findFirst().orElseThrow();
            log.info("Access log file imported fileName={} read={} written={} skipped={}",
                    fileName, step.getReadCount(), step.getWriteCount(), step.getFilterCount());
        } else {
            log.error("Access log import failed fileName={}", fileName,
                    execution.getAllFailureExceptions().stream().findFirst().orElse(null));
        }
    }

    private String sha256(Path file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
