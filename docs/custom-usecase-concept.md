# Custom Use-Case Concept: Document State & Status History

## 1. Selected Use-Case
- Choice: Document state with history log.
- Goal: Track lifecycle state of each document (e.g., received, processing, completed, rejected) with a full, immutable audit trail (what state changed, when, and why).

---

## 2. Entity Definitions (1:n Relation)

### A. Document Entity
- `currentStatus`: Current lifecycle state of the document (`RECEIVED`, `PROCESSING`, `SUMMARIZING`, `REVIEW_PENDING`, `COMPLETED`, `REJECTED`).

### B. DocumentStatusHistory Entity
- `id`: Long (PK, auto-increment)
- `documentId`: Long (reference to `documents.id`, indexed, not null, no foreign key)
- `status`: String / Enum (new state)
- `previousStatus`: String / Enum (state before this change, null on initial upload)
- `timestamp`: OffsetDateTime (timestamp of transition, not null)
- `comment`: String (optional note / reason, max 500 chars)

### C. Relationship
- `Document (1) <---> (n) DocumentStatusHistory`
- 1 Document has 0..n status history entries.
- Each history entry belongs to exactly 1 Document.

---

## 3. Business Components Concept

### Validation
- Transition check: Target status must be a valid follow-up state from current status (e.g., cannot jump directly from `REJECTED` to `COMPLETED`).
- Document check: Document ID must exist in database before creating history entry.
- Comment check: Optional, but max 500 characters if provided.
- Input validation: Jakarta Bean Validation (`@NotNull`, `@Size`) at boundary, custom business checks in service.

### Rules
- Rule 1 (Initial State): Uploading a document automatically assigns status `RECEIVED`.
- Rule 2 (Initial History): Creating a document automatically writes the first history entry (`status: RECEIVED, previousStatus: null, comment: "Document file uploaded"`).
- Rule 3 (Immutability): Status history entries are append-only. No update or manual delete allowed (audit trail integrity).
- Rule 4 (Lifecycle Binding): When a document is deleted, all associated status history entries are deleted in the same transaction.

### Logic
- `changeStatus(documentId, targetStatus, comment)`:
  1. Fetch Document by ID -> throw `DocumentNotFoundException` (404) if missing.
  2. Verify transition is permitted (`currentStatus -> targetStatus`) -> throw `InvalidStatusTransitionException` (422) if invalid.
  3. Update `document.currentStatus = targetStatus`.
  4. Create `DocumentStatusHistory` record with `previousStatus = oldStatus`, `status = targetStatus`, `timestamp = now()`, `comment`.
  5. Save Document and save History in single `@Transactional` method.
  6. Return updated domain model.
- `getStatusHistory(documentId)`:
  1. Verify Document exists -> throw `DocumentNotFoundException` (404) if missing.
  2. Fetch list from repository ordered by timestamp descending.
  3. Map DAL entities to BL domain models via MapStruct.

### Persistence
- PostgreSQL Tables:
  - `documents`: contains `current_status` column.
  - `document_status_histories`: table with the column `document_id` (indexed, no foreign key). `DocumentServiceImpl.deleteById` deletes the history rows and the document in one transaction.
- Spring Data JPA:
  - `DocumentRepository`: standard CRUD + update status.
  - `DocumentStatusHistoryRepository`: derived query `List<DocumentStatusHistory> findByDocumentIdOrderByTimestampDesc(Long documentId)`.

---

## 4. Business Workflow Outline

1. **Step 1: Document Ingestion (Upload)**
   - Client sends PDF via `POST /api/v1/documents/upload`.
   - Business service saves document with `currentStatus = RECEIVED`.
   - Business service logs initial history record: `(status: RECEIVED, comment: "Document file uploaded")`.
   - REST server sends an OCR job (`OcrMessage`) to RabbitMQ queue `paperless.ocr.queue`.

2. **Step 2: Processing (OCR / Inspection)**
   - `paperless-ocr-worker` receives the OCR job from the queue, runs Ghostscript and Tesseract and reports `STARTED` and `COMPLETED` back, which moves the status automatically.
   - Status transitions to `PROCESSING` (comment "OCR started").
   - History entry recorded.

3. **Step 3: Summary (Summarizing)**
   - Text extracted: status transitions to `SUMMARIZING` (comment "OCR completed"). The GenAI worker summarizes the text.
   - `SUMMARIZING` is set by the system only, a manual request for it is refused.
   - History entry recorded.

4. **Step 4: Verification (Review Pending)**
   - The summary result arrived: status updated to `REVIEW_PENDING` (comment "Summary generated", or "Summary failed" without a summary).
   - History entry recorded.

5. **Step 5: Final Decision (Approval / Rejection)**
   - Reviewer / User inspects document via WebUI.
   - Action: Approve -> status becomes `COMPLETED`.
   - Action: Reject -> status becomes `REJECTED` with optional comment.
   - History entry recorded.

---

## 5. REST Endpoints Summary

- `POST /api/v1/documents/upload`: Ingest new document, auto-assign `RECEIVED` status.
- `GET /api/v1/documents`: List documents (includes `currentStatus`).
- `GET /api/v1/documents/{id}`: Document details (includes `currentStatus`).
- `POST /api/v1/documents/{id}/status`: Transition document to new status (validates lifecycle graph).
- `GET /api/v1/documents/{id}/history`: Fetch full audit history for document (chronological descending).
- `GET /api/v1/documents/status-history/{id}`: Fetch single status history record by its ID.
- `DELETE /api/v1/documents/{id}`: Delete document, its history records, its file in RustFS and its search index entry.
