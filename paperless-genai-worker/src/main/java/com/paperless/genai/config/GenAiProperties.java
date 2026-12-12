package com.paperless.genai.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings for the Gemini call (prefix paperless.genai).
 * The application does not start without an API key.
 */
@ConfigurationProperties(prefix = "paperless.genai")
@Validated
public record GenAiProperties(
        @NotBlank String apiKey,
        @NotNull Duration timeout,
        @Positive int maxInputCharacters) {

    // The API key must never end up in a log line
    @Override
    public String toString() {
        return "GenAiProperties[apiKey=***, timeout=" + timeout + ", maxInputCharacters=" + maxInputCharacters + "]";
    }
}
