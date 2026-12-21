# Architecture & Design Decisions

State: final version 1.0.0.

## 1. Components

```mermaid
flowchart LR
    Browser["Web Browser"] -->|HTTP :80| WebUI["paperless-webui<br/>Nginx + React SPA"]
    WebUI -->|"/api/* reverse proxy"| REST["paperless-rest<br/>Spring Boot :8081"]
    REST -->|JPA / JDBC| DB[("PostgreSQL :5432")]
    REST -->|"store / delete PDF"| S3[("RustFS :9000<br/>console :9090")]
    REST -->|"full-text search"| ES[("Elasticsearch :9200")]
    REST -->|"publish OcrMessage"| MQ{{"RabbitMQ :5672<br/>UI :15672"}}
    MQ -->|"paperless.ocr.queue"| OCR["paperless-ocr-worker<br/>Spring Boot"]
    OCR -->|"download PDF"| S3
    OCR -->|"index OCR text"| ES
    OCR -->|"OcrResultMessage"| MQ
    MQ -->|"paperless.ocr.result.queue"| REST
    Kibana["Kibana :5601"] --> ES

    MQ -->|"paperless.genai.queue"| GenAI["paperless-genai-worker<br/>Spring Boot + Spring AI<br/>network genai"]
    GenAI -->|"SummaryResultMessage"| MQ
    MQ -->|"paperless.genai.result.queue"| REST
    GenAI -->|"HTTPS + API key"| Gemini(["Google Gemini API"])

    Batch["paperless-batch-service<br/>Spring Boot + Spring Batch<br/>network batch (internal)"] -->|"JPA / JDBC<br/>document_accesses, batch_*"| DB
    BatchVol[("volume batch_data<br/>/data/input, /data/archive")] --- Batch
    GenAI -.->|"test setup: GOOGLE_GEMINI_BASE_URL"| WireMock["WireMock<br/>test setup only"]
```

All services run with `docker compose up`. The REST server waits for healthy PostgreSQL, RabbitMQ, RustFS and Elasticsearch containers, the OCR worker for RabbitMQ, RustFS and Elasticsearch, the GenAI worker for RabbitMQ, the batch service for PostgreSQL (`depends_on` + `healthcheck`). Kibana is only used to look at the document index, no application depends on it.

PostgreSQL is used by the REST server and by the batch service. Both use the same database, but each application writes only its own tables: the REST server `documents` and `document_status_histories`, the batch service `document_accesses` and the Spring Batch tables `batch_*`. The OCR worker has no database access, it only reads the PDF from RustFS, writes to Elasticsearch and sends its result back as a message. The GenAI worker needs even less: the OCR text travels inside the OCR result event, so it needs no database, no RustFS and no Elasticsearch.

Network isolation: the OCR worker is only on the internal network `ocr-internal` (no internet). The GenAI worker is only on the network `genai` that it shares with RabbitMQ. It needs internet access for Gemini and nothing else, so it cannot reach PostgreSQL, RustFS or Elasticsearch. It runs with `cap_drop: ALL` and `no-new-privileges`. The Gemini API key comes from `.env` (`GEMINI_API_KEY`) as an environment variable of this one container, no browser client and no other container sees it.

The batch service is only on the internal network `batch` that it shares with PostgreSQL (`internal: true`, so no internet access), and PostgreSQL is also on the default network for the other services. It has no port and runs with `cap_drop: ALL` and `no-new-privileges`. Its files live in the named volume `batch_data` (`/data/input` and `/data/archive`). WireMock only exists in the test setup (`docker-compose.integration.yml`): it replaces Gemini for the end-to-end test and is not part of the normal stack.

## 2. Document Pipeline

```mermaid
sequenceDiagram
    participant UI as Web UI
    participant S as DocumentServiceImpl (REST)
    participant FS as RustFS
    participant DB as PostgreSQL
    participant MQ as RabbitMQ
    participant W as OcrJobServiceImpl (worker)
    participant ES as Elasticsearch
    participant G as SummaryJobServiceImpl (GenAI worker)
    participant AI as Google Gemini

    UI->>S: POST /api/v1/documents/upload
    S->>FS: store PDF (key = UUID.pdf)
    Note over S: @Transactional, rollback callback deletes the file again
    S->>DB: save document (RECEIVED, storagePath) + history
    S->>MQ: OcrMessage (documentId, storageKey)
    S-->>UI: 201 Created
    MQ->>W: OcrMessage
    W->>MQ: OcrResultMessage STARTED
    MQ->>S: STARTED
    S->>DB: status PROCESSING
    W->>FS: download PDF
    W->>W: Ghostscript (PDF to PNG, 300 dpi) + Tesseract per page
    W->>ES: index id = documentId, originalFilename, content
    W->>MQ: OcrResultMessage COMPLETED + OCR text
    Note over MQ: the exchange copies the event into paperless.ocr.result.queue and paperless.genai.queue
    MQ->>S: COMPLETED
    S->>DB: store ocrText, status SUMMARIZING
    MQ->>G: COMPLETED (STARTED is ignored)
    G->>AI: system prompt + OCR text between document tags (first 30000 characters)
    AI-->>G: summary
    G->>MQ: SummaryResultMessage COMPLETED + summary (FAILED + no summary if Gemini fails)
    MQ->>S: summary result
    S->>DB: store summary, status REVIEW_PENDING ("Summary generated" or "Summary failed")
    UI->>S: GET /api/v1/documents/search?query=Hello
    S->>ES: multi_match content + originalFilename, fuzziness AUTO
    S->>DB: load hits by id, append title matches
    S-->>UI: documents
```

The web UI reloads the list every 5 seconds while a listed document is `RECEIVED`, `PROCESSING` or `SUMMARIZING`, so the status changes appear without a page reload. While a dialog is open the list pauses, and an open details dialog refreshes its own document and history every 5 seconds instead.

### Messaging

All messages go through the durable direct exchange `paperless.document.exchange` as JSON (`JacksonJsonMessageConverter`). Rejected or exhausted messages are dead-lettered through the direct exchange `paperless.dlx`.

| Queue | Routing key | Producer | Consumer | Dead-letter queue (routing key) |
| :--- | :--- | :--- | :--- | :--- |
| `paperless.ocr.queue` | `document.ocr` | `OcrMessageProducer` (REST) | `OcrMessageListener` (OCR worker) | `paperless.ocr.dlq` (`document.ocr.dead`) |
| `paperless.ocr.result.queue` | `document.ocr.result` | `RabbitOcrResultPublisher` (OCR worker) | `OcrResultListener` (REST) | `paperless.ocr.result.dlq` (`document.ocr.result.dead`) |
| `paperless.genai.queue` | `document.ocr.result` (same key, a copy of every OCR result event) | `RabbitOcrResultPublisher` (OCR worker) | `SummaryJobListener` (GenAI worker) | `paperless.genai.dlq` (`document.genai.dead`) |
| `paperless.genai.result.queue` | `document.genai.result` | `RabbitSummaryResultPublisher` (GenAI worker) | `SummaryResultListener` (REST) | `paperless.genai.result.dlq` (`document.genai.result.dead`) |

The automatic status steps are `RECEIVED` -> `PROCESSING` ("OCR started") -> `SUMMARIZING` ("OCR completed") -> `REVIEW_PENDING` ("Summary generated" or "Summary failed"). `DocumentServiceImpl` walks them with one private helper (`walkStatus`) shared by `completeOcr`, `completeSummary` and `markSummaryFailed`.

## 3. Layers in paperless-rest

| Layer | Package | Content |
| :--- | :--- | :--- |
| Presentation | `controller`, `dto`, `mapper` | REST endpoints, CRUD specific DTOs, MapStruct DTO <-> model mappers |
| Business | `service`, `service.impl`, `service.model`, `service.validation` | Service interfaces + implementations, domain models, validators, interfaces for every integration (`DocumentStorage`, `DocumentSearchIndex`, `OcrJobPublisher`) |
| Integration | `storage`, `search`, `messaging` | `RustFsDocumentStorage` (AWS SDK), `ElasticsearchDocumentSearchIndex`, `OcrMessageProducer`, `OcrResultListener` and `SummaryResultListener` |
| Data access | `dal.persistence`, `dal.entity`, `dal.repository`, `dal.mapper` | Persistence services (only place with entities), JPA entities, Spring Data repositories |
| Cross-cutting | `exception`, `config` | Layer specific exceptions, `GlobalExceptionHandler`, validated properties per area (`RabbitMqProperties`, `RustFsProperties`) |

The business layer never sees JPA entities or SDK classes. Controllers only see DTOs and domain models. The worker uses the same split: `service` holds the interfaces (`DocumentStorage`, `OcrEngine`, `DocumentIndexer`, `OcrResultPublisher`), the technical packages (`storage`, `ocr`, `search`, `messaging`) hold the implementations.

The GenAI worker (`com.paperless.genai`) follows the same split with three interfaces in `service` (`SummaryGenerator`, `SummaryJobService`, `SummaryResultPublisher`). `GeminiSummaryGenerator` (package `genai`) implements the Gemini call, `RabbitSummaryResultPublisher` and `SummaryJobListener` (package `messaging`) the messaging, `SummaryJobServiceImpl` (`service.impl`) the job. It has no layers of its own beyond that and no mapper: it stores nothing and only exchanges two message records.

## 4. Design Decisions

| Decision | Why |
| :--- | :--- |
| `OcrMessage` carries only a reference (document id, storage key, filename, content type, upload time) | Queue messages stay small. The worker loads the PDF from RustFS by its key instead of receiving the bytes through the broker. |
| RustFS through the AWS SDK for Java v2 | RustFS is S3 compatible and its Java guide uses the AWS SDK. One bucket `paperless-documents`, created at startup if missing, unique object keys (`UUID.pdf`). |
| Tess4J for OCR, Ghostscript as a separate process | Tesseract reads images, not PDFs. Ghostscript renders every page to PNG first. Tess4J has no Ghostscript binding, so `gs` runs through `ProcessBuilder` with a timeout. |
| Indexing inside the OCR worker (`ElasticsearchDocumentIndexer`) | The worker already has the text. A third application would only forward it. |
| Result back as an event (`OcrResultMessage` with `STARTED` and `COMPLETED`) | The database stays owned by the REST server. The GenAI worker binds its own queue to the same routing key and gets a copy (see "Second queue on the OCR result event"). |
| OCR text inside the `COMPLETED` message | The worker has no database access and the text is small compared to the PDF. |
| Index holds only id, filename and content, not the title | The title can change in PostgreSQL at any time. The search adds the SQL title matches, so a document is findable by title right after the upload. |
| Search results are always loaded from PostgreSQL | Elasticsearch is not the source of truth. Deleted documents never show up, the status is always current. |
| No own index mapping | Elasticsearch derives `text` fields (analyzed, fuzzy possible) with a `.keyword` sub-field on the first save. |
| Direct exchange `paperless.document.exchange` | Producer does not need to know the queue. Routing keys `document.ocr`, `document.ocr.result` and `document.genai.result`. |
| `@Transactional` upload + transacted RabbitMQ channel | Metadata, history and message belong together. The message is only delivered after the database commit, so the worker never gets an id that is not in the database yet. |
| All listeners: 3 retries with backoff, then dead-letter queue | Short failures get a second chance. After that a message lands in the dead-letter queue of its queue (`paperless.ocr.dlq`, `paperless.ocr.result.dlq`, `paperless.genai.dlq`, `paperless.genai.result.dlq`, all through the exchange `paperless.dlx`) instead of being redelivered endlessly or lost, and stays visible for manual replay. |
| Document list sorted by upload time, newest first | A fixed order: without it the database returns rows in storage order and an edited document would jump to another position. |
| Durable queues declared by every app that uses them, with identical arguments | Declaration is idempotent, so the start order of the containers does not matter. |
| Status checked before every automatic change | A repeated `STARTED` or `COMPLETED` (redelivery) is ignored, a document the user already rejected keeps its status. |
| Second queue on the OCR result event | `paperless.genai.queue` is bound to the same routing key `document.ocr.result` as the REST queue, so the direct exchange copies every OCR result event into both queues and the OCR worker does not change. A second consumer on `paperless.ocr.result.queue` would steal events from the REST server, a second queue does not. The worker acts on `COMPLETED` (it carries the text) and ignores `STARTED`. The REST server declares the GenAI queue too, because it moves the document to `SUMMARIZING`: if the worker never started, the event waits in the queue instead of being dropped by the exchange. |
| Summary comes back as an event (`SummaryResultMessage` with `COMPLETED` or `FAILED`) | The GenAI worker has no database access, like the OCR worker. `FAILED` lets the document leave `SUMMARIZING` when Gemini cannot deliver, so no document waits for a summary that never comes. |
| Spring AI with an own Gemini client | `ChatClient` (Spring AI) with the model `gemini-3.5-flash-lite` and temperature 0.2. The `com.google.genai.Client` bean is built in `GenAiConfig`: the API key comes from the validated `GenAiProperties` (the application does not start without it), the HTTP timeout is set (Spring AI has no property for it) and the SDK's own retry is switched off to a single attempt, so retries happen in one place only. The older model `gemini-2.5-flash` is deprecated, `gemini-3.5-flash-lite` is the stable model recommended for new projects. No output token limit: thinking tokens count against it and could cut the answer to nothing, so the worker cuts the summary itself. |
| Fixed system prompt, text cut to 30000 characters, summary cut to 2000 characters | Instruction, context and output format are fixed in `GeminiSummaryGenerator`. The OCR text is wrapped in `<document>` tags, the prompt tells the model that this is data and to ignore instructions inside it, and the tags are removed from the text so it cannot close the delimiter. The limits keep the request small for the free quota and protect the list and poll responses from a manipulated document. |
| Status `SUMMARIZING` between `PROCESSING` and `REVIEW_PENDING` | The document is only ready for review when the whole pipeline ran, and the user sees that a summary is still being generated. The automatic steps are walked in a fixed order, so out-of-order results (REST server down, redelivery) still end correctly with a complete history. |
| `SUMMARIZING` is set by the system only | A manually set `SUMMARIZING` would wait for a summary that no job produces. The status request refuses it with `400` (Bean Validation `@AssertTrue` in `DocumentStatusChangeRequestDto`), neither UI offers it. `PROCESSING` -> `REVIEW_PENDING` stays for the manual path, and `SUMMARIZING` -> `REVIEW_PENDING` / `REJECTED` let a user move on when the worker is down. |
| Three exceptions for Gemini failures, one catch | `GeminiSummaryGenerator` turns every failure into `GenAiRequestException` (4xx except 429: invalid key, bad request, blocked content, empty answer), `GenAiRateLimitException` (429, extends `GenAiUnavailableException`) or `GenAiUnavailableException` (5xx, timeout, I/O). Messages carry only the HTTP status, no vendor details. `SummaryJobServiceImpl` catches `RuntimeException` around the generator call only and publishes `FAILED`, so every failure of the external call ends as a defined result event. |
| One retry layer for Gemini failures | Timeout, retry with backoff and circuit breaker sit on `GeminiSummaryGenerator.summarize`. The SDK retry is off, and Spring AI's own retry never applies to the Gemini model. The AMQP listener retry stays for everything outside the Gemini call (broken message, failing publish). Nested layers would multiply calls and quota. A rate limit is retried like an outage but does not open the circuit, because a burst of uploads is a quota problem, not an outage. |
| Optimistic locking (`@Version`) | Concurrent updates return `409 Conflict` instead of silently overwriting data. |
| No Flyway (dependency removed), schema from Hibernate `ddl-auto: update`, no foreign key on the history table | Two tables that changed often during the sprints. The service deletes history and document in one transaction, an index on `document_id` keeps the history lookup fast. Flyway can be added again once the schema is stable. |

## 5. Failure Cases & Stability Patterns

| Situation | Pattern | Result |
| :--- | :--- | :--- |
| RustFS down on upload or delete | timeout (`api-call-timeout` 120 s, `api-call-attempt-timeout` 30 s) + built-in SDK retry (3 attempts) | `StorageException`, `503`, nothing saved |
| Upload transaction rolls back after the file was stored (database or broker fails) | compensation: rollback callback (`TransactionSynchronization.afterCompletion`) deletes the file when Spring reports a rollback | `503`, no row, no file. With an unknown commit outcome the file is kept, because the row may exist |
| RabbitMQ down on upload | connect timeout 5 s | `MessageQueueException`, `503`, nothing saved |
| Elasticsearch down on search | connection timeout 2 s, socket timeout 5 s + Resilience4j circuit breaker `search` with fallback | `200` with the SQL title matches, after 5 failures the breaker opens for 10 s and skips Elasticsearch |
| Elasticsearch, RustFS or OCR fails in the worker | AMQP listener retry 3x (1 s, 2 s, 4 s), then dead-letter queue | job in `paperless.ocr.dlq`, document stays `PROCESSING`, user can reject it |
| Invalid OCR message or file already deleted | reject without requeue (no retry, it can never succeed) | message in the dead-letter queue at once, logged as `ERROR` (invalid) or `WARN` (missing file) |
| REST server cannot store an OCR result (database down) | AMQP listener retry 3x (1 s, 2 s, 4 s), then dead-letter queue | event in `paperless.ocr.result.dlq`, nothing is lost, it can be published again once the database is back |
| Ghostscript hangs | process timeout 120 s, the process is killed | `OcrException`, retried like other worker failures |
| Elasticsearch down on delete | best effort | document deleted, `WARN`, the leftover index entry never shows up |
| Invalid or placeholder API key (Gemini answers 400 or 403) | `GenAiRequestException`: not retried, ignored by the circuit breaker, caught in `SummaryJobServiceImpl` | `FAILED` result, document ends in `REVIEW_PENDING` without summary, history comment "Summary failed" |
| Rate limit (429) | `GenAiRateLimitException`: retried with backoff (4 attempts, 10 s, 20 s, 40 s), the circuit breaker ignores it | usually a summary after a later attempt, otherwise `FAILED` and "Summary failed". The circuit stays closed, so the next document is tried normally |
| Gemini outage or timeout (5xx, I/O, 60 s timeout) | `GenAiUnavailableException`: same retry, counted by the circuit breaker | `FAILED` result after the last attempt. After enough failures the circuit opens for 30 s and documents fail at once (`CallNotPermittedException`) without asking Gemini |
| Empty answer or empty OCR text | empty answer: `GenAiRequestException`. Empty text: no Gemini call | `FAILED` result, "Summary failed" |
| GenAI worker is down | the OCR result event waits in `paperless.genai.queue` | document stays `SUMMARIZING`, the worker catches up when it starts. Meanwhile a user can move the document to `REVIEW_PENDING` or `REJECTED` |
| GenAI worker was never started | the REST server declares `paperless.genai.queue` and its binding too | same as above, no event is dropped by the exchange |
| Publishing the summary result fails after a successful Gemini call | AMQP listener retry 3x runs the whole job again (costs quota) | after the last retry the event is in `paperless.genai.dlq`, the document stays `SUMMARIZING` until a user moves it on |
| Document deleted while its summary is generated | `completeSummary` and `markSummaryFailed` look the document up first | `WARN` `Ignored summary for a missing document`, nothing stored, no error, no retry |
| Results arrive out of order (REST server was down while the worker finished) | `walkStatus` walks the missing statuses from the current status, a concurrent save of the same document fails with an optimistic lock exception and the listener retry reloads it | the document ends in `REVIEW_PENDING` with `ocrText`, summary and a complete history |
| Invalid summary result (no id or status) or `COMPLETED` without summary | invalid: reject without requeue. No summary: `markSummaryFailed` | invalid: message in `paperless.genai.result.dlq`. No summary: document leaves `SUMMARIZING` |

### Stability patterns around the Gemini call

| Pattern | Configuration |
| :--- | :--- |
| Timeout | `paperless.genai.timeout` 60 s per attempt, set on the Gemini `Client` in `GenAiConfig` |
| Retry with backoff | Resilience4j `@Retry(name = "gemini")`: 4 attempts, 10 s start, factor 2 (10 s, 20 s, 40 s), only for `GenAiUnavailableException` (which includes the 429 subclass) |
| Circuit breaker | Resilience4j `@CircuitBreaker(name = "gemini")`: window 10 calls, at least 5 calls, 50% failure rate, open for 30 s. Records `GenAiUnavailableException`, ignores `GenAiRateLimitException` and `GenAiRequestException` |
| Fallback | no fallback method: `SummaryJobServiceImpl` catches the exception and publishes the `FAILED` result |
| Dead-letter queues | `paperless.genai.dlq` and `paperless.genai.result.dlq` for everything outside the Gemini call |

Both annotations sit on `GeminiSummaryGenerator.summarize` and need AspectJ (`spring-boot-starter-aspectj`). The retry wraps the circuit breaker, so every attempt is counted and an open circuit is not retried. The configuration is in the `resilience4j` block of the worker's `application.yaml`.

### Known limits

- A redelivered OCR `COMPLETED` event calls Gemini a second time. The REST server stores the newer summary and keeps the status.
- After the Gemini retries a document ends in `REVIEW_PENDING` without summary. There is no later automatic retry and no regenerate button.
- Only the first 30000 characters are summarized, the summary is cut at 2000 characters. Summaries differ between runs.
- Prompt injection inside a document is only mitigated by the system prompt and the removed delimiter tags.
- The summary is not part of the Elasticsearch index, the search covers the OCR text, the filename and the title.
- The imported accesses are only stored. There is no aggregation, no API and no UI for them.
- Access log files must be copied into the volume of the batch service (`docker compose cp`), there is no upload and no watching of an external folder.
- A broken file is retried at every run and logs an `ERROR` each time until someone removes it.

## 6. Batch Import

The batch service (`paperless-batch-service`, package `com.paperless.batch`) imports access logs of an external system: XML files that say which user viewed or downloaded which document and when. The format is defined in `docs/access-log.xsd`, samples are in `tests/sample-access-logs/`.

```mermaid
flowchart LR
    Sched["AccessLogImportScheduler<br/>@Scheduled (BATCH_CRON)"] -->|"per file in /data/input<br/>SHA-256 + file name as parameters"| Op["JobOperator.start"]
    Op --> Job["accessLogImportJob"]
    subgraph Import["importAccessLogStep (chunk, default 100)"]
        R["StaxEventItemReader<br/>JAXB, one access element"] --> P["AccessLogEntryProcessor<br/>validate + map<br/>invalid = skipped"] --> W["RepositoryItemWriter<br/>document_accesses"]
    end
    Job --> Import --> Arch["archiveAccessLogStep<br/>move to /data/archive"]
    Op -.->|"identical content already COMPLETED"| Arch2["archive without import"]
    W --> DB[("PostgreSQL")]
    Job -.->|"job metadata"| DB
```

The scheduler runs with the cron expression `paperless.batch.cron` in the zone `paperless.batch.zone` (default `0 0 1 * * *`, `Europe/Vienna`, set from `BATCH_CRON`). It lists the files matching the file pattern (`access-log-*.xml`) in the input folder, sorts them by name and starts the job once per file. The step reads one `access` element at a time with `StaxEventItemReader` and the JAXB marshaller (Spring OXM), so the file is never loaded as a whole. The processor validates every entry (Bean Validation on `AccessLogEntry`) and maps it with MapStruct. The writer saves the chunk (default 100 entries) in one transaction. After the import step the archive step moves the file to `/data/archive` as `<yyyyMMdd-HHmmss>-<file name>`.

### Tables

`document_accesses` (entity `DocumentAccessEntity`, created by Hibernate `ddl-auto: update`):

| Column | Type | Content |
| :--- | :--- | :--- |
| `id` | bigint, identity | primary key |
| `document_id` | bigint, not null, index | id of the accessed document, no foreign key |
| `user_name` | varchar(100), not null | user from the file |
| `action` | varchar(20), not null | `VIEW` or `DOWNLOAD` |
| `accessed_at` | timestamp (Instant), not null | time of the access |
| `source_file` | varchar(255), not null | name of the imported file |
| `imported_at` | timestamp (Instant), not null | time of the import |

The Spring Batch metadata (`batch_job_instance`, `batch_job_execution`, `batch_job_execution_params`, `batch_job_execution_context`, `batch_step_execution`, `batch_step_execution_context`) is created by Spring Batch (`spring.batch.jdbc.initialize-schema: always`) and holds the state of every run.

### Job identity

The job parameter `fileHash` (SHA-256 of the file content) identifies a job instance, the file name is a non-identifying parameter. Spring Batch never starts a completed instance a second time, so the same content is never imported twice, also not under another file name (`JobInstanceAlreadyCompleteException`). An interrupted run is restarted: the scheduler gets `JobExecutionAlreadyRunningException` for the execution that was left over from a stopped container, marks it with `JobOperator.recover` and starts the job again, which continues after the last committed chunk.

### Failure cases

| Situation | Behavior | Result |
| :--- | :--- | :--- |
| Broken XML file | the import step fails | job `FAILED`, `ERROR` `Access log import failed`, the file stays in the input folder and fails again with an `ERROR` at every run until it is removed or fixed. Chunks written before the error stay (restart continues after them) |
| Invalid entry (missing field, unknown action, id beyond the number range, impossible date) | processor returns `null` | entry skipped (counted in `filter_count`), `WARN` `Skipped invalid access log entry` with the field names only, never user names or other values |
| Same content again (also renamed) | `JobInstanceAlreadyCompleteException` | `WARN` `Access log file already imported`, file archived, no new rows |
| Run interrupted (container stopped) | the next run recovers the stale execution | `WARN` `Interrupted import recovered`, the import continues, the file is archived |
| Database down | starting the job fails | `ERROR`, the file stays in the input folder and is tried again at the next run |
| Archiving fails (for example folder not writable) | `AccessLogArchiveException` | `ERROR`, the other files continue. The rows are already imported, the next run repeats only the archive step |

### Design decisions

| Decision | Why |
| :--- | :--- |
| Spring Batch with the JDBC job repository | Chunk processing, skip counting and restart are provided by the framework. The run history lives in PostgreSQL and survives a container restart. |
| XML with JAXB and an XSD as the documented contract | The XSD is the agreement with the external system. The reader streams the file element by element. |
| Same database, own table, no foreign key to `documents` | One database is enough for this load. An external system may log accesses to documents that were deleted later, so the id must not be checked against `documents`. Each application writes only its own tables. |
| Content hash as job identity, archive tasklet instead of an error folder | Duplicates are detected by content, not by name. A failed file just stays in the input folder, so there is exactly one place to look and the next run retries it. |
| Schedule and time zone configurable (`BATCH_CRON`, default daily 01:00 `Europe/Vienna`) | A demo can shorten the schedule without a rebuild. |
| Internal network and named volume, files copied in with `docker compose cp` | The service needs nothing but PostgreSQL, so it has no internet access and no port. The volume keeps input and archive over container restarts. |
| No own interfaces in the batch service | The service has no replaceable integration. Only framework contracts are implemented (`ItemProcessor` of Spring Batch), the repository and the MapStruct mapper are generated by the frameworks. |

## 7. Error Handling & Logging

| Layer | Exceptions | HTTP result |
| :--- | :--- | :--- |
| Presentation | `MethodArgumentNotValidException`, `BindException` (Jakarta Validation) | 400 with `invalidParams` |
| Business | `BusinessLayerException`, `DocumentNotFoundException`, `InvalidStatusTransitionException` | 400 / 404 / 422 |
| Upload | `InvalidDocumentException`, `InvalidFileTypeException`, `MaxUploadSizeExceededException` | 400 / 415 / 413 |
| Spring MVC | malformed JSON, wrong path type, unknown URL, wrong method (`ResponseEntityExceptionHandler`) | 400 / 404 / 405 |
| Data access | `ObjectOptimisticLockingFailureException` | 409 |
| Storage | `StorageException` (wraps SDK exceptions) | 503 |
| Messaging | `MessageQueueException` (wraps `AmqpException`) | 503 |
| Search | `SearchException` | none, handled by the circuit breaker fallback |
| Anything else | `Exception` fallback | 500 with generic message |

The worker has its own exceptions (`StorageException`, `DocumentNotFoundInStorageException`, `OcrException`, `IndexingException`). They decide between retry and reject. The GenAI worker has `GenAiRequestException`, `GenAiRateLimitException` and `GenAiUnavailableException`, they decide between retry, circuit breaker and a `FAILED` result.

Logging uses SLF4J (`@Slf4j`) in the format `event text key=value`: `INFO` for events (upload, OCR started, indexed, result stored, summary received), `WARN` for rejected or ignored input and failed Gemini attempts (`Gemini call failed httpStatus=... retryable=...`), `ERROR` with the exception as last argument. File content, OCR text, summary text, prompts and the API key are never logged, only their length (and the Gemini token count). A document can be followed through all three apps by its `documentId` (and `storageKey`).

## 8. Testing Strategy

The tests form a pyramid, from many fast tests at the bottom to few slow ones at the top:

- Unit tests with JUnit 5 + Mockito for services, validators, mappers, producers, listeners and every integration class (`S3Client`, `ElasticsearchOperations` and `RabbitTemplate` are mocked).
- Controller slice tests with `@WebMvcTest` + `MockMvc` check status codes, JSON and ProblemDetail responses.
- Persistence tests with `@DataJpaTest` on an in-memory H2 database (PostgreSQL mode), so no container is needed.
- Context tests (`@SpringBootTest`) start each application with mocked infrastructure. A small Spring context test checks the circuit breaker and its fallback.
- GenAI worker: unit tests for `GeminiSummaryGenerator` use a mocked `ChatModel` (`ChatClient.builder(chatModel)`), so the prompt, the tag removal, both length limits and the mapping of 400, 403, 429, 503 and timeouts to the three exceptions are tested without Gemini. `SummaryJobServiceImpl`, `SummaryJobListener` and the publisher are tested with Mockito.
- `GeminiSummaryGeneratorResilienceTest` starts the whole worker context with a mocked `ChatModel` and short waits (test `application.yaml`): it is the only proof that the `@Retry` and `@CircuitBreaker` annotations are active (503 is called 4 times, 400 once, 429 is retried and keeps the circuit closed, the circuit opens after enough failures).
- No test and no CI job calls Gemini, so CI needs no API key (`.env.example` holds a placeholder). The real Gemini call is only checked by hand, because it needs a key and costs free quota.
- `TesseractOcrEngineTest` runs a real OCR on `HelloWorld.pdf`. It is skipped without `gs` and Tesseract (Windows) and runs in CI.
- Spring context tests (tag `integration`) run with the Gradle task `integrationTest`, the fast unit tests with `test`. `check` runs both.
- Batch service: unit tests for the processor, mapper, archiver, properties and scheduler (mocked `JobOperator`). `AccessLogImportJobIT` runs the whole job against a real PostgreSQL 16 started with Testcontainers (import and archive, same content twice, skipped entries, broken file), so it needs Docker. The recovery of an interrupted run is covered by the scheduler unit test with a mocked `JobOperator`.
- Black-box end-to-end test (`tests/integration`, `DocumentLifecycleIT`): a separate Gradle project talks to the running stack through nginx with `RestClient`, waits for the asynchronous steps with Awaitility and uploads, searches, changes and deletes one document with unique test data. Gemini is replaced by a WireMock stub (`docker-compose.integration.yml`), so no key is needed. The task is never up to date and always runs again.
- Coverage with JaCoCo in all four Gradle projects: `./gradlew check` fails below 70% line coverage (unit and integration tests together).
- Manual end-to-end checks: `tests/sprint3-queue-check.ps1` (upload reaches the worker), `tests/sprint4-search-check.ps1` (upload, OCR, status, search), `tests/sprint5-summary-check.ps1` (upload, summary, history, needs a real key), the batch check of the README (both sample files, database queries, archive), and the browser flow at `http://localhost/` (upload, live status, search, details with OCR text and summary, title edit, status change, delete). Failure cases were checked by stopping single containers: the GenAI worker (document waits in `SUMMARIZING` and catches up), the REST server (out-of-order results), a wrong API key (`Summary failed`), a forced 1 ms timeout in a one-off container (4 attempts, then the open circuit) and the batch service stopped during the import of a large file (the next run continued it without duplicates).
- GitHub Actions (`.github/workflows/ci.yml`) runs one job per Gradle application (`./gradlew check`, the batch job with Docker for Testcontainers), the web UI build, `docker compose build` and the end-to-end test job (stack with the WireMock override, then `./gradlew test` in `tests/integration`) on every push to `main` and the sprint branches and on every pull request to `main`.

## 9. Lessons Learned

- Splitting one big DTO into create / update / response DTOs makes validation per use case much clearer.
- Keeping entities inside a persistence layer made the business layer easier to test, because only models need to be mocked.
- A message broker introduces a second resource next to the database. We had to think about what happens when one of them fails (transaction + transacted channel).
- Health checks in Docker Compose are needed, otherwise the REST server starts before PostgreSQL or RabbitMQ is ready.
- Object storage has no transactions. A file that was already stored has to be removed again by a compensation when the database transaction rolls back.
- Native tools in a container (Tesseract, Ghostscript) need the right base image. The library version on the CI runner can differ from the container, so the real OCR test runs in CI too.
- An interface per integration made the failure cases easy to test: a mock can throw exactly the exception we want.
- Elasticsearch is only a search index. Loading the hits from PostgreSQL avoids stale or deleted documents in the result.
- A durable queue cannot be redeclared with new arguments, an existing broker has to drop the old queue once.
- A second queue with the same routing key is the simplest way to give a second consumer its own copy of an event. Competing consumers on one queue would have split the events.
- Libraries hide failures: Spring AI wraps every Gemini error in a plain `RuntimeException`, so the status code had to be searched in the cause chain, and the SDK retried on its own until we switched that off. Counting the log lines per attempt showed whether a hidden retry existed.
- Every external call needs a defined end state. The `FAILED` result event keeps documents from waiting forever in `SUMMARIZING` when Gemini is unavailable.
- A new enum value is not free in an existing database: Hibernate had created check constraints for the status columns, which refuse the new value until they are dropped (see README, Troubleshooting).
- Free-tier quota is a real constraint: tests never call Gemini, and the manual checks use as few uploads as possible.
- Spring Batch 6 moved packages (`org.springframework.batch.core.job`, `...infrastructure.item`) and replaced the old launcher by `JobOperator`, so older examples do not compile.
- With JPA and Spring Batch in one application the transaction manager is set explicitly on the steps, otherwise it is unclear which one a step uses.
- A step scoped reader is declared with its concrete type (`StaxEventItemReader`). With the interface type the proxy hides `ItemStream` and the stream callbacks (`open`, `close`) never run.
- A Testcontainers test against the real PostgreSQL version finds what H2 hides.
- An SDK can be stubbed through its base URL environment variable (`GOOGLE_GEMINI_BASE_URL`) without any code change in the worker.
- End-to-end tests need unique test data (title with a unique part) and must not depend on existing data, and they delete what they created.
- Gradle skips a test task whose inputs did not change. A test against a running stack therefore needs `outputs.upToDateWhen { false }`.

## 10. Tracked Work & References

- Repository: <https://github.com/David-Velichka/paperless-dms>
- Kanban board: GitHub Project "Paperless DMS - Scrum Kanban Board" (issues per sprint, labels `user-story` / `technical-task`)
- Changes per version: [`CHANGELOG.md`](../CHANGELOG.md)
- REST API: [`openapi.yaml`](openapi.yaml)
- Custom use case: [`custom-usecase-concept.md`](custom-usecase-concept.md)
