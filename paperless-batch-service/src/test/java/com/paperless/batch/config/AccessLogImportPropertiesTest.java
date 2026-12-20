package com.paperless.batch.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccessLogImportPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(PropertiesConfig.class);

    @EnableConfigurationProperties(AccessLogImportProperties.class)
    static class PropertiesConfig {
    }

    // GIVEN alle Einstellungen des Zugriffslog-Imports sind konfiguriert
    // WHEN der Kontext gestartet wird
    // THEN sind die Werte im AccessLogImportProperties-Record verfügbar
    @Test
    void validProperties_AreBound() {
        contextRunner
                .withPropertyValues(
                        "paperless.batch.cron=0 0 1 * * *",
                        "paperless.batch.zone=Europe/Vienna",
                        "paperless.batch.input-dir=/data/input",
                        "paperless.batch.archive-dir=/data/archive",
                        "paperless.batch.file-pattern=access-log-*.xml",
                        "paperless.batch.chunk-size=50")
                .run(context -> {
                    AccessLogImportProperties properties = context.getBean(AccessLogImportProperties.class);
                    assertEquals("0 0 1 * * *", properties.cron());
                    assertEquals("Europe/Vienna", properties.zone());
                    assertEquals(Path.of("/data/input"), properties.inputDir());
                    assertEquals(Path.of("/data/archive"), properties.archiveDir());
                    assertEquals("access-log-*.xml", properties.filePattern());
                    assertEquals(50, properties.chunkSize());
                });
    }

    // GIVEN der Cron-Ausdruck ist leer konfiguriert
    // WHEN der Kontext gestartet wird
    // THEN schlägt der Start mit einer Meldung zu paperless.batch fehl (Fail Fast)
    @Test
    void blankCron_FailsStartup() {
        contextRunner
                .withPropertyValues(
                        "paperless.batch.cron= ",
                        "paperless.batch.zone=Europe/Vienna",
                        "paperless.batch.input-dir=/data/input",
                        "paperless.batch.archive-dir=/data/archive",
                        "paperless.batch.file-pattern=access-log-*.xml",
                        "paperless.batch.chunk-size=50")
                .run(context -> {
                    assertNotNull(context.getStartupFailure());
                    assertTrue(context.getStartupFailure().getMessage().contains("paperless.batch"));
                });
    }

    // GIVEN der Eingabeordner fehlt in der Konfiguration
    // WHEN der Kontext gestartet wird
    // THEN schlägt der Start fehl (Fail Fast)
    @Test
    void missingInputDir_FailsStartup() {
        contextRunner
                .withPropertyValues(
                        "paperless.batch.cron=0 0 1 * * *",
                        "paperless.batch.zone=Europe/Vienna",
                        "paperless.batch.archive-dir=/data/archive",
                        "paperless.batch.file-pattern=access-log-*.xml",
                        "paperless.batch.chunk-size=50")
                .run(context -> assertNotNull(context.getStartupFailure()));
    }

    // GIVEN die Chunk-Größe ist 0
    // WHEN der Kontext gestartet wird
    // THEN schlägt der Start fehl (Fail Fast)
    @Test
    void chunkSizeZero_FailsStartup() {
        contextRunner
                .withPropertyValues(
                        "paperless.batch.cron=0 0 1 * * *",
                        "paperless.batch.zone=Europe/Vienna",
                        "paperless.batch.input-dir=/data/input",
                        "paperless.batch.archive-dir=/data/archive",
                        "paperless.batch.file-pattern=access-log-*.xml",
                        "paperless.batch.chunk-size=0")
                .run(context -> assertNotNull(context.getStartupFailure()));
    }
}
