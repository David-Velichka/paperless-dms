package com.paperless.batch.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;

/**
 * Settings of the access log import (prefix paperless.batch).
 * The application does not start with missing or invalid values.
 */
@ConfigurationProperties(prefix = "paperless.batch")
@Validated
public record AccessLogImportProperties(
        @NotBlank String cron,
        @NotBlank String zone,
        @NotNull Path inputDir,
        @NotNull Path archiveDir,
        @NotBlank String filePattern,
        @Positive int chunkSize) {
}
