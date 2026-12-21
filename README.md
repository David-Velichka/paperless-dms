# Paperless: Document Management System (Paperless DMS)

A lightweight Document Management System developed as part of the **Software Engineering 3 (SWEN3)** course at FH Technikum Wien.

## 1. Technology Stack

- **Java JDK**: Java 25 LTS
- **Framework**: Spring Boot 4.2.1
- **Security**: Spring Security 7.1 (Stateless `SecurityFilterChain`)
- **Persistence**: Spring Data JPA / Hibernate ORM
- **Database**: PostgreSQL 16 (Alpine)
- **Message Broker**: RabbitMQ 4 (Spring AMQP, JSON messages, dead-letter queues for failed OCR jobs, OCR results, summary jobs and summary results)
- **Object Storage**: RustFS 1.0.7 (S3 compatible, accessed with the AWS SDK for Java v2)
- **OCR**: Tesseract (Tess4J 5.22.0) with Ghostscript for the PDF to image conversion
- **Search**: Elasticsearch 9.5.7 (Spring Data Elasticsearch, full-text and fuzzy search), Kibana 9.5.7
- **Generative AI**: Spring AI 2.1 with Google Gemini (`gemini-3.5-flash-lite`) in the GenAI worker, generates a short summary of every document
- **Stability**: Resilience4j circuit breaker with fallback on the search, Resilience4j retry with backoff and circuit breaker around the Gemini call (a failed summary ends as a `FAILED` result event), timeouts on all outbound clients
- **Batch Import**: Spring Batch 6.1.1 (managed by Spring Boot 4.2.1) with JAXB (Spring OXM) for the XML import of access logs
- **Object Mapping**: MapStruct 1.6.3 (compile-time mappers, pure functions)
- **Frontend SPA**: React 19, TypeScript, Vite
- **Web Server / Reverse Proxy**: Nginx Alpine
- **Testing**: JUnit 5, Mockito, MockMvc, DataJpaTest (with H2 in PostgreSQL compatibility mode), Testcontainers, WireMock, Awaitility, JaCoCo coverage
- **CI**: GitHub Actions
- **Orchestration**: Docker Compose with multi-container health checks

---

## 2. Running the System Locally

### Prerequisites
- Docker & Docker Compose installed and running. Give Docker Desktop about 4 GB of memory, because Elasticsearch and Kibana need it.
- (Optional for local development) JDK 25 and Node.js 26+.

### Step 0: Create the `.env` file
User names and passwords are read from a `.env` file. Copy the example file and set your own values:

```bash
cp .env.example .env          # Windows PowerShell: Copy-Item .env.example .env
```

| Variable | Used for |
|---|---|
| `POSTGRES_USER`, `POSTGRES_PASSWORD` | PostgreSQL container and the database login of `paperless-rest` |
| `RABBITMQ_DEFAULT_USER`, `RABBITMQ_DEFAULT_PASS` | RabbitMQ container, `paperless-rest`, `paperless-ocr-worker` and `paperless-genai-worker` |
| `RUSTFS_ACCESS_KEY`, `RUSTFS_SECRET_KEY` | RustFS object storage and its console login (access key at least 3, secret key at least 8 characters, empty values are refused) |
| `GEMINI_API_KEY` | Google Gemini API key for `paperless-genai-worker`, created in [Google AI Studio](https://aistudio.google.com/app/apikey), never committed |

`.env` is listed in `.gitignore` and must never be committed. If you change the PostgreSQL values after the first start, the existing database volume keeps the old login (use `docker compose down -v` to recreate it).

**Gemini key and privacy:** `docker compose up` stops with a message if `GEMINI_API_KEY` is missing. The placeholder from `.env.example` starts everything, but every summary then ends as "Summary failed" until a real key is set. According to the [Gemini API terms](https://ai.google.dev/gemini-api/terms) (effective March 23, 2026) Google may use prompts and answers of unpaid services (free quota) to improve its products, human reviewers may read them, and Google asks not to submit sensitive, confidential or personal information.
In the European Economic Area, Switzerland and the United Kingdom the terms of the paid services apply to the free tier too (no use for product improvement). Even so, do not upload confidential documents while you use a free key.

### Step 1: Start Services with Docker Compose
From the repository root (`paperless-dms/`):

```bash
docker compose up -d --build
```

This starts:
1. `paperless-postgres`: PostgreSQL database on port `5432`.
2. `paperless-rabbitmq`: RabbitMQ broker on port `5672`, management UI on port `15672` (login: `RABBITMQ_DEFAULT_USER` / `RABBITMQ_DEFAULT_PASS` from your `.env`).
3. `paperless-rustfs`: RustFS object storage (S3 API) on port `9000`, web console on port `9090` (login: `RUSTFS_ACCESS_KEY` / `RUSTFS_SECRET_KEY` from your `.env`).
4. `paperless-elasticsearch`: Elasticsearch (single node, security disabled for local use) on port `9200`.
5. `paperless-kibana`: Kibana on port `5601` (waits until Elasticsearch is healthy).
6. `paperless-rest`: Backend REST API on port `8081` (waits until PostgreSQL, RabbitMQ, RustFS and Elasticsearch are healthy).
7. `paperless-ocr-worker`: OCR worker consuming `paperless.ocr.queue`: loads the PDF from RustFS, runs Ghostscript and Tesseract, indexes the text in Elasticsearch and reports the result back on `paperless.ocr.result.queue` (waits until RabbitMQ, RustFS and Elasticsearch are healthy).
8. `paperless-genai-worker`: GenAI worker with its own queue `paperless.genai.queue` that receives every OCR result event, asks Google Gemini for a short summary of the text and reports it back on `paperless.genai.result.queue` (waits until RabbitMQ is healthy, needs `GEMINI_API_KEY`).
9. `paperless-batch-service`: Batch service that imports the access log files (`access-log-*.xml`) from its input folder `/data/input` into PostgreSQL (table `document_accesses`) on schedule (default daily at 01:00 Vienna time) and moves them to `/data/archive`. It has no port and only talks to PostgreSQL (waits until PostgreSQL is healthy).
10. `paperless-webui`: Web Server & React SPA on port `80` (reverse proxies `/api/` to `paperless-rest:8081`).

### Step 2: Access the Application
| Service | Port | URL | Login |
|---|---|---|---|
| Paperless Web UI (nginx, proxies `/api/` to the REST server) | 80 | [http://localhost/](http://localhost/) | none |
| REST API via nginx | 80 | [http://localhost/api/v1/documents](http://localhost/api/v1/documents) | none |
| Backend health check | 80 / 8081 | [http://localhost/api/v1/health](http://localhost/api/v1/health) | none |
| Paperless REST server (direct) | 8081 | [http://localhost:8081](http://localhost:8081) | none |
| Swagger UI (generated API documentation, backend port only) | 8081 | [http://localhost:8081/swagger-ui/index.html](http://localhost:8081/swagger-ui/index.html) | none |
| RabbitMQ Management UI | 15672 | [http://localhost:15672](http://localhost:15672) | `RABBITMQ_DEFAULT_USER` / `RABBITMQ_DEFAULT_PASS` from `.env` |
| RabbitMQ AMQP broker | 5672 | `amqp://localhost:5672` | same as above |
| RustFS Console | 9090 | [http://localhost:9090](http://localhost:9090) | `RUSTFS_ACCESS_KEY` / `RUSTFS_SECRET_KEY` from `.env` |
| RustFS S3 API | 9000 | [http://localhost:9000](http://localhost:9000) | same as above |
| Elasticsearch (returns the version JSON) | 9200 | [http://localhost:9200](http://localhost:9200) | none (security disabled for local use) |
| Kibana (needs about a minute after the start) | 5601 | [http://localhost:5601](http://localhost:5601) | none |
| PostgreSQL (database `paperless`) | 5432 | `localhost:5432` | `POSTGRES_USER` / `POSTGRES_PASSWORD` from `.env` |

The OCR worker (`paperless-ocr-worker`) has no port, it only talks to RabbitMQ, RustFS and Elasticsearch. The GenAI worker (`paperless-genai-worker`) has no port either, it only talks to RabbitMQ. The batch service (`paperless-batch-service`) has no port either, it only talks to PostgreSQL.

**Batch service configuration** (`paperless.batch`, set as environment variables of the container; the schedule can also be set with `BATCH_CRON` in `.env`):

| Property | Environment variable | Default |
|---|---|---|
| `paperless.batch.cron` | `PAPERLESS_BATCH_CRON` | `0 0 1 * * *` (Spring cron with seconds: daily at 01:00) |
| `paperless.batch.zone` | `PAPERLESS_BATCH_ZONE` | `Europe/Vienna` |
| `paperless.batch.input-dir` | `PAPERLESS_BATCH_INPUTDIR` | `/data/input` |
| `paperless.batch.archive-dir` | `PAPERLESS_BATCH_ARCHIVEDIR` | `/data/archive` |
| `paperless.batch.file-pattern` | `PAPERLESS_BATCH_FILEPATTERN` | `access-log-*.xml` |
| `paperless.batch.chunk-size` | `PAPERLESS_BATCH_CHUNKSIZE` | `100` |

A changed schedule needs `docker compose up -d paperless-batch-service` to take effect.

### Sprint 3 Check: Upload leads to a worker log entry
Upload a PDF via the Web UI or the script below, then look at the worker log:

```powershell
.\tests\sprint3-queue-check.ps1
docker compose logs paperless-ocr-worker
# ... Received OCR job documentId=1 filename='sample.pdf' contentType=application/pdf uploadedAt=... storageKey=...
```

### Sprint 4 Check: Upload HelloWorld.pdf and search "Hello"
1. Open [http://localhost/](http://localhost/) and upload `tests/sample-documents/HelloWorld.pdf`.
2. Wait until the status badge shows `Review Pending` (about 10 to 30 seconds, the list refreshes by itself).
3. Type `Hello` into the search box: the document is listed. The search is fuzzy, `Helo` finds it as well.

### Sprint 5 Check: Upload HelloWorld.pdf and read the generated summary
Needs a real Gemini key in `.env` (`GEMINI_API_KEY`, see Step 0) and `docker compose up -d --build` after you set it.
1. Upload `tests/sample-documents/HelloWorld.pdf` in the Web UI at [http://localhost/](http://localhost/), or with `POST http://localhost/api/v1/documents/upload` through nginx (or `POST http://localhost:8081/api/v1/documents/upload` directly at the REST server), form fields `file` and optional `title`.
2. Wait until the status badge shows `Review Pending` (the status passes `Processing` and `Summarizing`, the list refreshes by itself).
3. Open the details: the section "Summary (AI generated)" shows the summary. It is also in `GET http://localhost/api/v1/documents/{id}` (field `summary`) and in the database:
   bash:
   ```bash
   echo "select id, current_status, length(summary) from documents order by id desc limit 3;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   ```
   PowerShell:
   ```powershell
   "select id, current_status, length(summary) from documents order by id desc limit 3;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   ```
4. The history of the document shows RECEIVED, PROCESSING ("OCR started"), SUMMARIZING ("OCR completed") and REVIEW_PENDING ("Summary generated").

The same check as a script (exit code 1 if something fails, it prints the summary length, never the text):
```powershell
.\tests\sprint5-summary-check.ps1
```

### Sprint 6 Check: End-to-end integration test
One test (`tests/integration`) runs the whole document story against the running stack, through nginx. It needs no Gemini key: the override file `docker-compose.integration.yml` replaces Gemini with a WireMock stub that answers every summary request with a fixed text.

Prerequisites: Docker running, port 80 free, any JDK 17 or newer on the `PATH` (Gradle itself needs it, the build then downloads JDK 25 for the test).

1. Create `.env` if not done (Step 0, the placeholder Gemini key is enough).
2. Start the stack with both compose files:
   ```bash
   docker compose -f docker-compose.yml -f docker-compose.integration.yml up -d --build
   ```
3. Run the test from its own folder (Gradle must run there): `cd tests/integration`, then `./gradlew test` (Windows: `.\gradlew.bat test`).

The test uploads `HelloWorld.pdf` with a unique title ("Integration test ...") and checks:
- the upload returns `RECEIVED` and the status walks to `REVIEW_PENDING`,
- the OCR text contains "Hello World" and a summary is stored,
- the history is complete (`RECEIVED`, `PROCESSING`, `SUMMARIZING`, `REVIEW_PENDING` with their comments),
- the search finds the document for `Hello` and for the fuzzy `Helo`,
- a manual transition to `COMPLETED` works,
- after the delete the document answers 404 and the search no longer finds it.

Expected result: `BUILD SUCCESSFUL` and 1 test passed. The report is in `tests/integration/build/reports/tests/test/index.html`. The test only touches its own document and removes it at the end, even if it fails. The task always runs again (it is never `UP-TO-DATE`). Another URL: `./gradlew test -Ppaperless.baseUrl=http://host:port`.

Which command when:

| Goal | Command |
|---|---|
| Normal use (real Gemini) | `docker compose up -d` |
| Test setup (summaries come from the stub, not from Gemini) | `docker compose -f docker-compose.yml -f docker-compose.integration.yml up -d --build` |
| Back to normal | `docker compose up -d --remove-orphans` |
| Stop after the test setup | `docker compose down --remove-orphans` |

### Sprint 6 Check: Batch import of access logs
The batch service (`paperless-batch-service`) imports XML access log files from its input folder into the table `document_accesses` and then moves them to the archive folder. The XML format is defined in `docs/access-log.xsd`, two samples are in `tests/sample-access-logs/`. The document ids in the samples are not checked against existing documents.

1. Start the stack (`docker compose up -d`) and copy the first sample into the input folder:
   ```bash
   docker compose cp tests/sample-access-logs/access-log-2026-12-17.xml paperless-batch-service:/data/input/
   ```
2. Shorten the schedule so the import runs every 10 seconds (the real schedule is daily at 01:00):
   ```bash
   BATCH_CRON='*/10 * * * * *' docker compose up -d paperless-batch-service
   ```
   PowerShell: `$env:BATCH_CRON='*/10 * * * * *'; docker compose up -d paperless-batch-service`
3. Wait for the log line (`docker compose logs paperless-batch-service`):
   ```
   Access log file imported fileName=access-log-2026-12-17.xml read=10 written=10 skipped=0
   ```
4. Query the database. bash:
   ```bash
   echo "select source_file, count(*) from document_accesses group by source_file;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   echo "select document_id, action, count(*) from document_accesses group by document_id, action order by document_id;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   echo "select job_execution_id, status, exit_code, start_time, end_time from batch_job_execution order by job_execution_id desc limit 5;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   echo "select step_name, status, read_count, write_count, filter_count from batch_step_execution order by step_execution_id desc limit 5;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   ```
   PowerShell (same queries, each one as `"<sql>" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'`):
   ```powershell
   "select source_file, count(*) from document_accesses group by source_file;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   "select document_id, action, count(*) from document_accesses group by document_id, action order by document_id;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   "select job_execution_id, status, exit_code, start_time, end_time from batch_job_execution order by job_execution_id desc limit 5;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   "select step_name, status, read_count, write_count, filter_count from batch_step_execution order by step_execution_id desc limit 5;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'
   ```
   Expected: 10 rows for `access-log-2026-12-17.xml`, a `COMPLETED` job execution and an `importAccessLogStep` with `read_count` 10, `write_count` 10, `filter_count` 0.
5. The file is archived with a time prefix and the input folder is empty:
   ```bash
   docker compose exec paperless-batch-service ls /data/archive /data/input
   ```
6. Copy the same file again (the same `docker compose cp` as in step 1, e.g. with the target name `paperless-batch-service:/data/input/access-log-copy.xml`): the log says `Access log file already imported`, the file is archived and the row counts stay the same (the content is the identity of an import, not the file name).
7. The second sample `access-log-2026-12-18.xml` has 8 valid and 2 invalid entries (unknown action, missing document id): the log shows `read=10 written=8 skipped=2` and two `Skipped invalid access log entry` warnings that name only the invalid fields.
8. Restore the schedule: unset the variable first, then recreate the container. bash:
   ```bash
   unset BATCH_CRON
   docker compose up -d paperless-batch-service
   ```
   PowerShell:
   ```powershell
   Remove-Item Env:BATCH_CRON; docker compose up -d paperless-batch-service
   ```

Warning: a `BATCH_CRON` that stays set in your shell makes every later `docker compose up -d` recreate the batch service with the short schedule.

A file with broken XML ends as failed (`Access log import failed`), stays in the input folder and fails again at every run until it is removed (`docker compose exec paperless-batch-service rm /data/input/<file>`).

Batch service tests (in `paperless-batch-service`):
- `./gradlew check` runs the unit tests, the integration test and the 70% coverage gate. It needs Docker, because the integration test (`AccessLogImportJobIT`) starts a PostgreSQL container with Testcontainers.
- `./gradlew test` runs only the unit tests (no Docker needed).
- `./gradlew integrationTest` runs only the job test.

### Step 3: Verify Service Status
```bash
docker compose ps
```
All containers should report `running` (postgres, rabbitmq, rustfs and elasticsearch `healthy`).

**Existing RabbitMQ volume:** `paperless.ocr.queue` and `paperless.ocr.result.queue` are declared with a dead-letter exchange (`paperless.dlx`). Failed OCR jobs land in `paperless.ocr.dlq`, OCR results the REST server could not store land in `paperless.ocr.result.dlq`. A broker that still holds one of the old queues without these arguments refuses the new declaration with `PRECONDITION_FAILED`, and `paperless-rest` and `paperless-ocr-worker` do not start. Delete both queues once in the RabbitMQ Management UI (Queues and Streams, Delete) or run `docker compose down -v`. Fresh clones are not affected.

### Troubleshooting
- **After an upgrade documents stay `PROCESSING` and the REST log shows `violates check constraint`** (the OCR result ends in `paperless.ocr.result.dlq`): a database created by an older version has check constraints on the status columns that refuse `SUMMARIZING`. Drop them once (the data is kept), then move the waiting OCR results back as described under "A document stays `PROCESSING`" below:
  ```sql
  ALTER TABLE documents DROP CONSTRAINT IF EXISTS documents_current_status_check;
  ALTER TABLE document_status_histories DROP CONSTRAINT IF EXISTS document_status_histories_status_check;
  ALTER TABLE document_status_histories DROP CONSTRAINT IF EXISTS document_status_histories_previous_status_check;
  ```
  Paste it into the `psql` prompt that `docker compose exec postgres sh -c 'psql -U $POSTGRES_USER -d paperless'` opens, or run `docker compose down -v` (deletes all local data). Or run each statement with the pipe form from the Sprint 5 Check, for example in bash: `echo "ALTER TABLE documents DROP CONSTRAINT IF EXISTS documents_current_status_check;" | docker compose exec -T postgres sh -c 'psql -U $POSTGRES_USER -d paperless'`.
- **Documents end in `Review Pending` without a summary and the history says "Summary failed"**: the Gemini call failed. Look at `docker compose logs paperless-genai-worker`: `Gemini call failed httpStatus=400` or `403` means an invalid or placeholder `GEMINI_API_KEY`. Set a real key in `.env` and run `docker compose up -d paperless-genai-worker` (uploads made before stay without summary, there is no regenerate button, upload the document again). `httpStatus=429` is the rate limit of the free quota: the worker retries up to 4 times (10 s, 20 s, 40 s apart) and only then reports "Summary failed", so wait a minute between many uploads. `httpStatus=-1 retryable=true` is a timeout or a network problem, `httpStatus=-1 retryable=false` an empty answer from Gemini.
- **A document stays `Summarizing`**: the GenAI worker is not running or its result could not be stored. Start it with `docker compose up -d paperless-genai-worker`, the waiting event is processed. A failed summary job lands in `paperless.genai.dlq`, a summary result the REST server could not store in `paperless.genai.result.dlq` (RabbitMQ Management UI). The document can also be moved on to `Review Pending` or `Rejected` in the web UI.
- **The integration test fails with "no summary"**: the stack runs without the stub and the Gemini call failed (placeholder key). Start it with both compose files as in the Sprint 6 Check, or set a real `GEMINI_API_KEY`. If the stack was started with both files, look at `docker compose logs paperless-genai-worker paperless-wiremock`.
- **`./gradlew test` in `tests/integration` says `JAVA_HOME is not set` or no `java` found**: install any JDK 17 or newer and put it on the `PATH` (or set `JAVA_HOME`). Gradle needs it to start, the build downloads JDK 25 itself.
- **A file stays in the input folder of the batch service**: the import of this file failed. Look at `docker compose logs paperless-batch-service` (the log names the file and the cause) and remove or fix the file (`docker compose exec paperless-batch-service rm /data/input/<file>`).
- **The batch log says `already imported`**: a file with the same content was imported before (also under another name). It is archived without new rows in `document_accesses`.
- **The batch log says `Interrupted import recovered`**: the container was stopped during an import, the next run continued it.
- **The batch service integration test fails** (`./gradlew check` in `paperless-batch-service`): Docker is not running. Testcontainers needs Docker to start PostgreSQL.
- **The batch service cannot read a copied file**: make the file readable (`chmod 644 <file>`) before `docker compose cp`.
- **`docker compose up` fails with `Conflict. The container name "/paperless-postgres" is already in use`**: every service has a fixed container name, and containers with these names still exist from another copy of the project (for example an older clone in a different folder). Run `docker compose down` in that other copy, or list the old containers with `docker ps -a --filter "name=paperless-"` and remove them with `docker rm <name>`. This removes only the containers, the data in the volumes stays.
- **The stack does not start because port 80 is busy** (the web UI container binds port 80): stop the program that uses it (often another web server or a local nginx) and run the `docker compose up` command again.
- **Elasticsearch exits with `vm.max_map_count` too low** (Docker Desktop on Windows): `wsl -d docker-desktop sysctl -w vm.max_map_count=262144`, then `docker compose up -d` again.
- **Web UI answers `502 Bad Gateway`** after only `paperless-rest` was recreated: nginx still points to the old container address. Run `docker compose restart paperless-webui`.
- **`docker compose build` stops with `additional privileges requested`** (some Docker Compose versions on Windows): `$env:BUILDX_BAKE_ENTITLEMENTS_FS=0; docker compose build` (PowerShell) or `BUILDX_BAKE_ENTITLEMENTS_FS=0 docker compose build` (bash).
- **A document stays `PROCESSING`**: usually the OCR job failed after all retries and is in `paperless.ocr.dlq` (RabbitMQ Management UI), see `docker compose logs paperless-ocr-worker`. If the worker logged `OCR result sent ... status=COMPLETED`, the REST server could not store the result (for example PostgreSQL was down) and the event is in `paperless.ocr.result.dlq`. Once the cause is fixed, move it back with the RabbitMQ Management UI (Queues and Streams, `paperless.ocr.result.dlq`, Get messages, then publish the payload again to `paperless.document.exchange` with routing key `document.ocr.result`). The document can also be rejected in the web UI.

### Step 4: Stop Services
```bash
docker compose down
# Or to also clean persistent database volumes:
docker compose down -v
```

---

## 3. Running Automated Tests

Tests run without external Docker containers by using the isolated in-memory test profile (`src/test/resources/application.yaml`). Only `paperless-batch-service` needs Docker, because its integration test starts a PostgreSQL container with Testcontainers.

In every Gradle app, `./gradlew test` runs the unit tests, `./gradlew integrationTest` runs the tests that start a Spring context (tag `integration`) and `./gradlew check` runs both plus the 70% coverage gate.

Execute all tests (Windows: `.\gradlew.bat`):
```bash
cd paperless-rest
./gradlew test          # unit tests + JaCoCo report (build/reports/jacoco/test/html/index.html)
./gradlew check         # unit and integration tests, fails if line coverage is below 70%

cd ../paperless-ocr-worker
./gradlew check         # unit and integration tests + JaCoCo, also fails below 70% line coverage

cd ../paperless-genai-worker
./gradlew check         # unit and integration tests + JaCoCo, also fails below 70% line coverage

cd ../paperless-batch-service
./gradlew check         # unit tests + integration test (needs Docker) + JaCoCo, also fails below 70% line coverage
```

`TesseractOcrEngineTest` runs a real OCR on `HelloWorld.pdf`. It is skipped when `gs` or Tesseract is not installed (for example on Windows) and runs in CI, where both are installed.

The end-to-end integration test against the running stack is described in the "Sprint 6 Check: End-to-end integration test" above.

The same checks run automatically in GitHub Actions on every push to `main` and the sprint branches and on every pull request to `main`.

---

## 4. API Documentation & Test Scripts

- **OpenAPI 3.0 Specification**: Located at `docs/openapi.yaml`.
- **Architecture & Design Decisions**: Located at `docs/architecture.md`.
- **Batch service**: Located at `paperless-batch-service/` (Spring Batch import of access logs).
- **Access log XML format**: Defined in `docs/access-log.xsd`, two sample files are in `tests/sample-access-logs/`.
- **Test scripts** (`tests/`): `document-upload-tests.http` / `.ps1` (upload, search, update), `custom-usecase-tests.http` (status and history), `sprint3-queue-check.ps1` (upload reaches the worker), `sprint4-search-check.ps1` (upload, OCR, search), `sprint5-summary-check.ps1` and `genai-summary-tests.http` (upload, summary, history, needs a real Gemini key).
- **Integration test** (`tests/integration/`): Gradle project with `DocumentLifecycleIT` (end-to-end test of the document story) and `wiremock/mappings/` (Gemini stub). `docker-compose.integration.yml` in the repository root adds the stub to the stack.

---

## 5. Document Status Lifecycle

Every document has a status. A change is only accepted along these transitions, every other change is answered with `422 Unprocessable Content` (see `docs/openapi.yaml`):

| From | Allowed target status |
|---|---|
| `RECEIVED` | `PROCESSING`, `REJECTED` |
| `PROCESSING` | `SUMMARIZING` (system only), `REVIEW_PENDING`, `REJECTED` |
| `SUMMARIZING` | `REVIEW_PENDING`, `REJECTED` |
| `REVIEW_PENDING` | `COMPLETED`, `REJECTED`, `PROCESSING` |
| `COMPLETED` | none (final) |
| `REJECTED` | none (final) |

The first steps happen automatically: when the OCR worker starts a job the document moves to `PROCESSING`, when the text is recognized and indexed it moves to `SUMMARIZING`, when the GenAI worker reports its result (a summary or a failure, the history comment says "Summary generated" or "Summary failed") it moves to `REVIEW_PENDING`. `SUMMARIZING` is never accepted as a manual target (`400`), the web UI never offers it. A user then completes, rejects or sends the document back to `PROCESSING` in the web UI, which offers all 10 transitions above except the system-only one. Every change is stored in the status history with an optional comment (no comment is stored as `null`).