package com.paperless.genai.exception;

/**
 * Gemini rejected the request or returned no answer (invalid key, bad request, blocked content). Retrying does not help.
 */
public class GenAiRequestException extends RuntimeException {

    public GenAiRequestException(String message, Throwable cause) {
        super(message, cause);
    }

    public GenAiRequestException(String message) {
        super(message);
    }
}
