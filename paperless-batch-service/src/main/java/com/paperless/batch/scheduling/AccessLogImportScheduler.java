package com.paperless.batch.scheduling;

import com.paperless.batch.config.AccessLogImportProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class AccessLogImportScheduler {

    private final AccessLogImportProperties properties;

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
            log.info("Access log file found fileName={}", file.getFileName());
        }
    }
}
