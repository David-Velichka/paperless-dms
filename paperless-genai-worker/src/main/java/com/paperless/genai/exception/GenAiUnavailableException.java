package com.paperless.genai.exception;

/**
 * Gemini could not be reached or failed on its side (server error, timeout, I/O error). A later attempt can work.
 */
public class GenAiUnavailableException extends RuntimeException {

    public GenAiUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
