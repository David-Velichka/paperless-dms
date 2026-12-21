package com.paperless.batch.file;

import com.paperless.batch.config.AccessLogImportProperties;
import com.paperless.batch.exception.AccessLogArchiveException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

@Component
@RequiredArgsConstructor
@Slf4j
public class AccessLogFileArchiver {

    private static final DateTimeFormatter PREFIX = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final AccessLogImportProperties properties;

    /**
     * Moves the file to the archive folder as {@code <yyyyMMdd-HHmmss>-<file name>}.
     */
    public Path archive(Path file) {
        String prefix = PREFIX.format(ZonedDateTime.now(ZoneId.of(properties.zone())));
        Path target = properties.archiveDir().resolve(prefix + "-" + file.getFileName());
        try {
            Files.createDirectories(properties.archiveDir());
            Files.move(file, target);
        } catch (IOException e) {
            throw new AccessLogArchiveException("Could not archive access log file " + file.getFileName(), e);
        }
        log.info("Access log file archived fileName={} archivedAs={}", file.getFileName(), target.getFileName());
        return target;
    }
}
