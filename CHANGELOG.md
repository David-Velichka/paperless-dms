# Changelog

All notable changes to the Paperless Document Management System will be documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] - 2026-12-21
### Added
- End-to-end integration test project `tests/integration` (black-box test through nginx with `RestClient` and Awaitility).
- WireMock stub for the Gemini API via `docker-compose.integration.yml`, so the test needs no real API key.
- New `paperless-batch-service` (Spring Batch, daily schedule, configurable folder, file pattern and chunk size). It imports XML access logs into the table `document_accesses`, archives processed files, protects against duplicates by the content hash of the file and recovers interrupted imports.
- XML schema `docs/access-log.xsd` and sample files in `tests/sample-access-logs/`.
- CI jobs for the batch service and the end-to-end integration test.
- Separate `integrationTest` Gradle tasks for tests that start a Spring context or a container.

### Changed
- Dependency updates: Spring Boot 4.2.1, Gradle 9.9.4, Spring AI 2.1.1, AWS SDK BOM 2.61.4, springdoc 3.3.0, Tess4J 5.22.0, RustFS 1.0.7, Elasticsearch and Kibana 9.5.7, web UI packages.
- Tests use Jackson 3 (`JsonMapper`).
- Version 1.0.0 in all Gradle projects, `openapi.yaml`, Swagger UI info and the web UI.

### Removed
- Unused Flyway dependencies, H2 console and the explicit Jackson 2 dependency.

### Fixed
- README commands for Windows PowerShell (psql via standard input, PowerShell code blocks).
- OpenAPI description of the status history order ("newest first").

## [0.5.0] - 2026-12-11
### Added
- New `paperless-genai-worker` (Spring Boot, Spring AI, Google Gemini). It consumes every OCR result event from its own queue `paperless.genai.queue`, sends the recognized text to Gemini (`gemini-3.5-flash-lite`) and publishes a `SummaryResultMessage` (`COMPLETED` with the summary or `FAILED`) on `paperless.genai.result.queue`.
- `paperless-genai-worker` container in `docker-compose.yml` on its own network `genai` (only the worker and RabbitMQ, internet access for Gemini), `cap_drop: ALL`, `no-new-privileges`. `GEMINI_API_KEY` in `.env` (`.env.example` holds a placeholder, compose stops if the variable is missing).
- The REST server consumes the summary results (`SummaryResultListener`) and stores the summary in PostgreSQL. It also declares the GenAI queue, so an OCR result event waits there even if the worker never ran.
- New document status `SUMMARIZING` between `PROCESSING` and `REVIEW_PENDING`. History comments: "OCR completed", "Summary generated" or "Summary failed". `SUMMARIZING` is set by the system only, a manual change to it returns `400`.
- Dead-letter queues `paperless.genai.dlq` for failed summary jobs and `paperless.genai.result.dlq` for summary results the REST server could not store.
- Stability patterns around the Gemini call: HTTP timeout (60 s), Resilience4j retry with exponential backoff (4 attempts, 10 s, 20 s, 40 s), Resilience4j circuit breaker, a `FAILED` result as fallback. A rate limit (429) is retried but does not open the circuit, a bad request or invalid key (other 4xx) is not retried.
- Prompt with a delimiter against prompt injection, the text is cut to 30000 characters and the summary to 2000 characters.
- Web UI: section "Summary (AI generated)" in the details, status `Summarizing` (badge, filter, counted as Processing), live refresh while a summary is generated.
- Unit tests for the worker (mocked `ChatModel`, Resilience4j context test) with a 70% line coverage gate, CI job `paperless-genai-worker`.
- `tests/sprint5-summary-check.ps1` and `tests/genai-summary-tests.http`.

### Changed
- `completeOcr` moves the document to `SUMMARIZING` instead of `REVIEW_PENDING`. The automatic steps share one helper that walks the missing statuses in order.
- The web UI offers exactly the transitions the API accepts for a manual change (all 10 transitions except the system-only `PROCESSING` -> `SUMMARIZING`, so `SUMMARIZING` is never offered as a target). The upload message mentions the summary.
- `tests/sprint4-search-check.ps1` accepts `SUMMARIZING` or `REVIEW_PENDING` (the search needs only the OCR text).
- `docs/architecture.md`: GenAI worker, full pipeline sequence, messaging table, failure cases of the summary, stability patterns, testing strategy and lessons learned.
- Version 0.5.0 in all Gradle projects, `openapi.yaml`, Swagger UI info and the web UI.

### Fixed
- The retry recoverer no longer prints rejected messages in the logs of the REST server and both workers (OCR result messages contain the document text).

## [0.4.0] - 2026-11-24
### Added
- RustFS (S3 compatible object storage), Elasticsearch and Kibana containers in `docker-compose.yml`, RustFS keys in `.env`.
- Uploaded PDFs are stored in RustFS (AWS SDK for Java v2, bucket `paperless-documents`, key `UUID.pdf` in `storagePath`). Deleting a document also deletes its file. Storage failures return `503`.
- OCR worker: loads the PDF from RustFS, converts it with Ghostscript and recognizes the text with Tesseract (Tess4J). The worker image is based on Ubuntu 26.04 with Tesseract and Ghostscript installed.
- The worker indexes the OCR text in Elasticsearch (index `paperless-documents`, id = document id).
- Result channel: the worker sends `OcrResultMessage` (`STARTED`, `COMPLETED` with the text) on `paperless.ocr.result.queue`. The REST server stores `ocrText` and moves the status `RECEIVED` -> `PROCESSING` -> `REVIEW_PENDING`.
- Full-text and fuzzy search through Elasticsearch on content and filename, plus the title search, results loaded from PostgreSQL.
- Stability patterns: timeouts for RustFS and Elasticsearch, compensation that deletes the stored file when the upload transaction rolls back, Resilience4j circuit breaker with title search fallback, dead-letter queues `paperless.ocr.dlq` for failed OCR jobs and `paperless.ocr.result.dlq` for OCR results the REST server could not store.
- Web UI: recognized text in the details, status refreshes by itself while OCR runs, title edit, all allowed status transitions.
- 70% line coverage gate for the worker, real OCR test in CI.
- `tests/sprint4-search-check.ps1` and `tests/sample-documents/HelloWorld.pdf`.

### Changed
- List and search responses leave out `ocrText`, only `GET /api/v1/documents/{id}` contains it.
- Upload accepts a file only if its name ends with `.pdf` and its content starts with the PDF signature `%PDF-` (before: name or content type was enough), otherwise `415`.
- The open details dialog refreshes the document and its history every 5 seconds while OCR runs. An unsaved title is kept when the status changes.
- `GET /api/v1/documents` returns the documents sorted by upload time, newest first. Before, an edited document moved to another position.
- Search placeholder and upload message in the web UI mention the content search.
- Web UI shows readable status names (`Review Pending` instead of `REVIEW_PENDING`), toasts appear below the header instead of over the table, the delete dialog names everything that is removed.
- Swagger UI shows the title `Paperless REST API` and version `0.4.0` (`springdoc.open-api.info` in `application.yaml`).
- Hibernate parameter logging set from `TRACE` to `INFO`.
- Spring Boot 4.2.0, Node 26, React 19 and the latest GitHub Actions.

### Removed
- Unused record `ElasticsearchConfig` (standard `spring.elasticsearch.*` properties instead). The old `RustFsConfig` record is now the validated `RustFsProperties`, `RustFsConfig` builds the `S3Client`.
- Unused `getDocumentStatus` in the web UI (it called an endpoint that does not exist).

### Fixed
- A hanging or interrupted Ghostscript process is killed instead of running on.
- nginx waits up to 130 s for the REST server, so a slow storage call ends with the backend's `503` instead of a `504` from nginx.
- `tests/document-upload-tests.ps1` used `-o /dev/null`, which does not exist on Windows, and ended with curl exit code 23.
- `docs/custom-usecase-concept.md` described a foreign key that does not exist.

## [0.3.1] - 2026-11-13
### Added
- Configuration through `.env` (template: `.env.example`): `docker-compose.yml` and both `application.yaml` files reference variables. CI copies `.env.example` before `docker compose build`.
- Backend PDF check on upload (`InvalidFileTypeException`, HTTP 415) and HTTP 413 for files above 50 MB, both as `ProblemDetail`.
- `GlobalExceptionHandler` extends `ResponseEntityExceptionHandler`: malformed JSON, unknown enum values, wrong path types, unknown URLs, wrong methods and missing parts now return 4xx `ProblemDetail` instead of 500.
- `AuditableEntity` (`@MappedSuperclass`) with `createdAt` and `modifiedAt`, used by `DocumentEntity`.
- `OcrJobPublisher` interface, the business layer no longer depends on the messaging package.
- `RabbitMqProperties` (`paperless.rabbitmq.*`) with validation: the backend does not start if a name is blank.
- Index on `document_status_histories.document_id`.
- Swagger UI at `http://localhost:8081/swagger-ui/index.html` (springdoc 3.2.0).
- README: `.env` setup, Swagger UI and the status lifecycle.

### Changed
- All log statements use the format `event text key=value`.
- Timestamps are created in UTC.
- A blank status change comment is stored as `null`.
- Upload test scripts expect 415 for a non-PDF file. The worker log line is `Received OCR job documentId=...`, the queue check scripts were adapted.
- `DocumentModelTest` covers all 25 status pairs.

### Removed
- Unused entity mapping methods in `DocumentStatusHistoryMapper` (the DAL has its own mapper).
- Shell variants of the test scripts (`tests/*.sh`), the PowerShell and `.http` versions stay.

### Fixed
- Deleting a document is one transaction (`DocumentServiceImpl.deleteById`), so the document and its status history are removed together or not at all.

## [0.3.0] - 2026-10-30
### Added
- RabbitMQ 4 broker container (`paperless-rabbitmq`) with management UI and health check in `docker-compose.yml`.
- `OcrMessageProducer` publishes an `OcrMessage` to `paperless.ocr.queue` on every document upload (transacted channel, delivered after the database commit).
- New `paperless-ocr-worker` Spring Boot application consuming the OCR queue and logging received jobs (OCR processing itself follows in Sprint 4).
- Worker listener retry: 3 retries with backoff (1s, 2s, 4s), then reject without requeue. Invalid messages (no document id) are not retried.
- `MessageQueueException` mapped to HTTP 503 Service Unavailable when the broker is not reachable.
- `PUT /api/v1/documents/{id}` to update document metadata (title).
- GitHub Actions CI workflow (backend tests, worker tests, web UI build, `docker compose build`).
- JaCoCo coverage report with 70% line coverage gate, domain model unit tests.
- `docs/architecture.md` with component and sequence diagrams, design decisions, testing strategy and lessons learned.
- `tests/sprint3-queue-check.ps1` and `.sh` for the Sprint 3 queue check.

### Changed
- Document upload is one transaction: if the OCR message cannot be sent, metadata and history are rolled back.
- `DocumentController` uses the CRUD specific DTOs (`DocumentCreateDto`, `DocumentUpdateDto`, `DocumentResponseDto`).
- Empty upload now throws `InvalidDocumentException` and returns a 400 ProblemDetail instead of an empty body.
- Gradle foojay toolchain resolver updated to 1.0.0 (required for Gradle 9).

### Removed
- Legacy composite `DocumentDto` and its mapper methods.

### Fixed
- Invalid YAML in `openapi.yaml` (unquoted example value).
- Responses after saving an existing document now contain the new `version` and `modifiedAt` (`saveAndFlush` in `DocumentPersistenceService`).
- Upload no longer hangs up to 60s when RabbitMQ is down: `spring.rabbitmq.connection-timeout: 5s`, then 503.

## [0.2.2] - 2026-10-20
### Added
- Standard Spring Security `SecurityFilterChain` (`permitAll()`) providing baseline security infrastructure without requiring authentication credentials.
- Wired semantic domain exceptions: `DocumentNotFoundException` (HTTP 404 Not Found) and `InvalidStatusTransitionException` (HTTP 422 Unprocessable Content) in business services and domain models adhering to RFC 7807 `ProblemDetail`.

### Changed
- Completely removed residual mock actor fields (`changedBy`) across entities, database schema, domain models, DTOs, service interfaces, and frontend UI components.
- Aligned test scripts (`document-upload-tests.ps1`, `document-upload-tests.sh`, `document-upload-tests.http`, `custom-usecase-tests.http`) and architectural concept documentation to `/api/v1/*` routes.
- Updated project `README.md` with complete Sprint 2 deliverables, multi-container access instructions (`http://localhost/`), and test guidelines.

## [0.2.1] - 2026-10-20
### Removed
- Removed user authentication, JWT tokens, login endpoints (`/api/v1/auth/login`, `/api/v1/auth/me`), and user management to streamline architecture and eliminate out-of-scope complexity.

## [0.2.0] - 2026-10-15
### Added
- React 18 TypeScript Single-Page Application (SPA) in `paperless-webui`.
- Nginx Alpine reverse proxy routing static assets on `/` and API requests on `/api/v1/`.
- Multi-layer form and model validation with `@ValidFilename` path traversal checks.
- Optimistic Concurrency Control (`@Version`) with HTTP 409 Conflict handling.

### Changed
- Migrated REST endpoints to versioned paths (`/api/v1/*`).
- Standardized error responses on RFC 7807 `ProblemDetail`.
- Segmented monolithic DTOs into CRUD command and query DTOs (`DocumentCreateDto`, `DocumentUpdateDto`, `DocumentResponseDto`).
- Enforced Anti-Corruption Layer (ACL) via dedicated persistence services (`DocumentPersistenceService`, `DocumentStatusHistoryPersistenceService`).
- Made DELETE endpoints strictly idempotent returning HTTP 204 No Content.

## [0.1.0] - 2026-10-01
### Added
- Spring Boot 4 REST API server (`paperless-rest`).
- PostgreSQL 16 containerized relational database persistence.
- Document upload endpoint (`POST /api/v1/documents/upload`).
- Status history aggregate (4th use case) tracking document lifecycle transitions.
- Compile-time MapStruct mapping between domain models and DAL entities.
