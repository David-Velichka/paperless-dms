package com.paperless.rest.service;

import com.paperless.rest.service.model.DocumentModel;

import java.util.List;

/**
 * Service interface for business logic operations on documents.
 * Ensures loose coupling between Presentation and Business layers.
 */
public interface DocumentService {
    DocumentModel save(DocumentModel documentModel);
    DocumentModel update(Long id, DocumentModel changes);
    DocumentModel findById(Long id);
    List<DocumentModel> findAll();
    List<DocumentModel> search(String query);
    void deleteById(Long id);
    DocumentModel uploadDocument(DocumentModel documentModel, byte[] content);
    void markOcrStarted(Long id);
    void completeOcr(Long id, String ocrText);
    void completeSummary(Long id, String summary);
    void markSummaryFailed(Long id);
}
