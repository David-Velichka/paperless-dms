package com.paperless.genai.service;

/**
 * Creates a short summary of a document text with a generative AI model.
 */
public interface SummaryGenerator {

    String summarize(String text);
}
