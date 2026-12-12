package com.paperless.genai.exception;

/**
 * Gemini answered with 429 (quota or rate limit). Handled like an outage, but it is no sign of a broken service.
 */
public class GenAiRateLimitException extends GenAiUnavailableException {

    public GenAiRateLimitException(String message, Throwable cause) {
        super(message, cause);
    }
}
