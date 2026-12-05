package com.paperless.genai.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GenAiPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(PropertiesConfig.class);

    @EnableConfigurationProperties(GenAiProperties.class)
    static class PropertiesConfig {
    }

    // GIVEN alle GenAI-Einstellungen sind konfiguriert
    // WHEN der Kontext gestartet wird
    // THEN sind die Werte im GenAiProperties-Record verfügbar
    @Test
    void validProperties_AreBound() {
        contextRunner
                .withPropertyValues(
                        "paperless.genai.api-key=secret-key",
                        "paperless.genai.timeout=30s",
                        "paperless.genai.max-input-characters=1000")
                .run(context -> {
                    GenAiProperties properties = context.getBean(GenAiProperties.class);
                    assertEquals("secret-key", properties.apiKey());
                    assertEquals(Duration.ofSeconds(30), properties.timeout());
                    assertEquals(1000, properties.maxInputCharacters());
                });
    }

    // GIVEN der API-Key ist leer konfiguriert
    // WHEN der Kontext gestartet wird
    // THEN schlägt der Start mit einer Meldung zu paperless.genai fehl (Fail Fast)
    @Test
    void blankApiKey_FailsStartup() {
        contextRunner
                .withPropertyValues(
                        "paperless.genai.api-key= ",
                        "paperless.genai.timeout=30s",
                        "paperless.genai.max-input-characters=1000")
                .run(context -> {
                    assertNotNull(context.getStartupFailure());
                    assertTrue(context.getStartupFailure().getMessage().contains("paperless.genai"));
                });
    }

    // GIVEN das Timeout fehlt in der Konfiguration
    // WHEN der Kontext gestartet wird
    // THEN schlägt der Start fehl (Fail Fast)
    @Test
    void missingTimeout_FailsStartup() {
        contextRunner
                .withPropertyValues(
                        "paperless.genai.api-key=secret-key",
                        "paperless.genai.max-input-characters=1000")
                .run(context -> assertNotNull(context.getStartupFailure()));
    }

    // GIVEN GenAiProperties mit einem API-Key
    // WHEN toString() aufgerufen wird
    // THEN enthält der Text den Key nicht
    @Test
    void toString_HidesApiKey() {
        GenAiProperties properties = new GenAiProperties("secret-key", Duration.ofSeconds(60), 30000);

        assertFalse(properties.toString().contains("secret-key"));
    }
}
