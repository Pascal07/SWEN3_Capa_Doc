# SWEN3_Capa_Doc

[![Java](https://img.shields.io/badge/Java-25-orange.svg?style=flat&logo=openjdk)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1.1-brightgreen.svg?style=flat&logo=springboot)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16--alpine-blue.svg?style=flat&logo=postgresql)](https://www.postgresql.org/)
[![RustFS](https://img.shields.io/badge/RustFS-1.0.4_(S3)-DEA584.svg?style=flat&logo=rust)](https://rustfs.com/)
[![Elasticsearch](https://img.shields.io/badge/Elasticsearch-9.4.5-005571.svg?style=flat&logo=elasticsearch)](https://www.elastic.co/elasticsearch)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED.svg?style=flat&logo=docker)](https://www.docker.com/)
[![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3--management--alpine-orange.svg?style=flat&logo=rabbitmq)](https://www.rabbitmq.com/)
[![Ollama](https://img.shields.io/badge/Ollama-CPU--only-6CC24A.svg?style=flat&logo=ollama)](https://ollama.com/)
[![Tesseract OCR](https://img.shields.io/badge/Tesseract_OCR-4.1.1-blue.svg?style=flat&logo=tesseract)](https://github.com/tesseract-ocr/tesseract)


A Document Management System (DMS) designed for archiving documents with automated OCR processing, local Gen-AI summaries, full-text search, password-protected share links, and Google OAuth2 login.

---

## 📋 Features

- 📁 **Document Archiving:** Secure PDF storage in RustFS (S3-compatible object storage) with metadata in PostgreSQL.
- 🔍 **Automated OCR:** Queue-based optical character recognition via Ghostscript & Tesseract (`OcrWorker`).
- 🤖 **Gen-AI Summaries:** Local CPU-only document summarization via Ollama (`qwen2.5:1.5b`) and `GenAIWorker`.
- 🔎 **Full-Text Search:** High-performance relevance-ranked search with highlighting and automatic filename updates powered by Elasticsearch (`IndexWorker` + `GET /api/documents/search`).
- 🔗 **Password-Protected Share Links *(Additional Use Case)*:** Time-limited, BCrypt-hashed share links with unique 8-character short codes and public download page (`/share/:shortCode`).
- 🔐 **Google OAuth2 / OIDC Login:** Backend-for-Frontend (BFF) session login with `ownerSub`-based isolation (see [`docs/OAUTH2_GOOGLE_LOGIN.md`](docs/OAUTH2_GOOGLE_LOGIN.md) for the dev/Bruno testing exception).
- ⚡ **RESTful API:** Spring Boot backend with full CRUD support, centralized PostgreSQL ownership, and MapStruct DTO mapping.

---

## 🛠️ Tech Stack

| Component | Technology | Version / Details |
| :--- | :--- | :--- |
| **Backend** | Java / Spring Boot | Eclipse Temurin 25 / Spring Boot 4.1.1 |
| **Database** | PostgreSQL | 16-Alpine *(exclusively accessed by `CapaDocAPI`)* |
| **Object Storage** | RustFS (S3-compatible) | 1.0.4 (AWS SDK for Java v2) |
| **Message Broker** | RabbitMQ | 3-management-alpine |
| **OCR Engine** | Tesseract OCR & Ghostscript | Local container execution (`deu+eng`, 300 DPI) |
| **Search Engine** | Elasticsearch | 9.4.5 (`co.elastic.clients:elasticsearch-java:9.4.5`) |
| **Indexing Worker** | Spring Boot (`IndexWorker`) | Consumes `indexing.queue`, indexes/deletes in Elasticsearch |
| **GenAI LLM Server** | Ollama (CPU-only) | `ollama/ollama:latest` with local model `qwen2.5:1.5b` (no API key) |
| **GenAI Worker** | Spring Boot (`GenAIWorker`) | Consumes `genai.queue`, generates summaries via Ollama, publishes to `summary.result.queue` |
| **Containerization**| Docker & Docker Compose | Multi-stage build |
| **API Testing** | Bruno | Pre-configured collection |

---
## 🚀 Getting Started

### Prerequisites

- [Docker](https://docs.docker.com/get-docker/) & Docker Compose
- [Bruno](https://www.usebruno.com/) *(optional, recommended for testing API endpoints)*
- Java 25 JDK *(only needed for local, non-containerized builds)*

---

### Run with Docker Compose

1. **Configure Environment Variables**

   Ensure a `.env` file exists in the project root alongside `docker-compose.yaml` (see `.env.example`):

   ```env
   # PostgreSQL Configuration (used only by CapaDocAPI)
   DB_NAME=capadoc_db
   DB_USER=your_user
   DB_PASSWORD=your_password

   # RabbitMQ Configuration
   RABBITMQ_USER=your_user
   RABBITMQ_PASSWORD=your_password

   # Elasticsearch Configuration
   ELASTICSEARCH_URL=http://elasticsearch:9200
   ELASTICSEARCH_INDEX=documents
   ```

2. **Start the Services**

   Build the containers and start services in the background:

   ```bash
   docker compose up -d --build
   ```

   - **Frontend UI (via nginx):** Available at `http://localhost/` (and `http://localhost:4200`)
   - **Backend API:** Available at `http://localhost:8081`
   - **Elasticsearch:** Available at `http://localhost:9200`
   - **Kibana (optional `tools` profile):** Available at `http://localhost:5601` (`docker compose --profile tools up -d`)
   - **PostgreSQL:** Running on port `5432`
   - **RustFS S3 API:** Available on port `9000`
   - **RustFS Web Console:** Available at `http://localhost:9001`
   - **RabbitMQ AMQP:** Available on port `5672`
   - **RabbitMQ Management UI:** Available at `http://localhost:15672`
   - **OCR Worker:** Running as the `ocr-worker` container (stateless, no DB connection)
   - **Indexing Worker:** Running as the `index-worker` container (stateless, no DB connection)
   - **Ollama LLM Server:** Running on port `11434` (`ollama-pull` downloads `qwen2.5:1.5b` automatically on first startup)
   - **GenAI Worker:** Running as the `genai-worker` container (stateless, no DB connection)

3. **Monitor Logs**

   To follow the logs of all containers in real time:

   ```bash
   docker compose logs -f
   ```

   Or follow logs for the API / Workers specifically:

   ```bash
   docker compose logs -f api ocr-worker index-worker genai-worker ollama
   ```

4. **Stop the Services**

   To stop and remove containers and networks:

   ```bash
   docker compose down
   ```

   *(Add `-v` to also remove the database and Elasticsearch volumes: `docker compose down -v`)*

---

## 🔎 Elasticsearch, Kibana & OpenSearch

### Elasticsearch Configuration (Dev Setup)

Elasticsearch runs in `docker-compose.yaml` using the pinned image `docker.elastic.co/elasticsearch/elasticsearch:9.4.5`, matching the Spring Boot 4.1.1 managed Java API Client (`co.elastic.clients:elasticsearch-java:9.4.5`):

- **Single-Node Mode:** `discovery.type=single-node`
- **Dev-Only Security Deactivation:** `xpack.security.enabled=false` and `xpack.security.http.ssl.enabled=false` are enabled **strictly for local development** so the services and local developers can inspect `http://localhost:9200` without TLS/certificate setup. In production, X-Pack Security (`ELASTICSEARCH_USERNAME` / `ELASTICSEARCH_PASSWORD` + TLS) must be enabled.
- **Memory Limit:** Bounded via `ES_JAVA_OPTS=-Xms512m -Xmx512m`.
- **Persistence:** Named volume `elasticsearch-data` mounted at `/usr/share/elasticsearch/data`.
- **Environment Configuration:** Inside the Docker network, services connect via `ELASTICSEARCH_URL=http://elasticsearch:9200`; for local host execution, `http://localhost:9200` is used.
- **Index Mapping (`documents`):** Automatically and idempotently initialized on startup with fields `documentId` (`keyword`), `filename` (`text` with `keyword` subfield), `content` (`text`), and `uploadedAt` (`date`).

### Host Requirement: `vm.max_map_count`

Elasticsearch requires a virtual memory map count (`vm.max_map_count`) of at least `262144`. If the Elasticsearch container fails to start on Linux (or WSL2) with a `max virtual memory areas vm.max_map_count [...] is too low` error, increase it on the host:

```bash
# Apply immediately until next reboot:
sudo sysctl -w vm.max_map_count=262144

# Persist permanently across reboots:
echo "vm.max_map_count=262144" | sudo tee -a /etc/sysctl.conf
sudo sysctl -p
```

### Optional: Kibana (`tools` Compose Profile)

A matching **Kibana 9.4.5** service (`docker.elastic.co/kibana/kibana:9.4.5`) is configured under the optional Docker Compose profile `tools` on port `5601`. Because it uses a profile, a normal `docker compose up` does not start Kibana unless explicitly requested:

```bash
docker compose --profile tools up -d
```

Once started, Kibana is accessible at [`http://localhost:5601`](http://localhost:5601).

### OpenSearch as an Open-Source Alternative

**OpenSearch** is a community-driven, Apache 2.0-licensed open-source fork of Elasticsearch 7.10.2 and Kibana 7.10.2 (initiated by AWS and partners after Elastic changed its licensing model in 2021). It provides comparable distributed full-text search, Lucene-based indexing, REST APIs, and OpenSearch Dashboards as an alternative to Kibana. In this project, we remain with **Elasticsearch** because Spring Boot 4 natively manages the official `co.elastic.clients:elasticsearch-java` client in its dependency BOM, Elasticsearch 8.16+/9.x once again offers an AGPLv3 open-source licensing option alongside its free Basic tier, and the course specification directly targets Elasticsearch.

---

## 🐇 RabbitMQ, OCR Worker, Indexing Worker & Status Queue

RabbitMQ decouples document uploads from OCR processing, Elasticsearch indexing, and asynchronous status reporting back to the REST-Server.

### RabbitMQ setup

RabbitMQ is started by Docker Compose with the `rabbitmq:3-management-alpine`
image. Configure its credentials in the root `.env` file:

```env
RABBITMQ_USER=your_user
RABBITMQ_PASSWORD=your_password
```

The credentials are used by the API, the OCR Worker, and the Indexing Worker. Do not commit
real credentials to the repository.

The RabbitMQ Management UI is available at
[`http://localhost:15672`](http://localhost:15672) after startup.

### Exchanges, queues, and routing keys

| Resource | Name | Purpose |
| :--- | :--- | :--- |
| OCR exchange | `ocr.exchange` | Direct exchange receiving OCR jobs |
| OCR queue | `ocr.queue` | Durable queue consumed by the OCR Worker |
| OCR routing key | `ocr.routingkey` | Routes messages from the exchange to `ocr.queue` |
| OCR Dead-letter exchange | `ocr.dlx` | Receives rejected or failed OCR messages |
| OCR Dead-letter queue | `ocr.dlq` | Stores OCR messages that could not be processed |
| OCR Dead-letter routing key | `ocr.dlq.routingkey` | Routes messages to `ocr.dlq` |
| Indexing exchange | `indexing.exchange` | Direct exchange receiving extracted OCR text and delete events |
| Indexing queue | `indexing.queue` | Durable queue consumed by `IndexWorker` |
| Indexing routing key | `indexing.routingkey` | Routes messages from `indexing.exchange` to `indexing.queue` |
| Indexing Dead-letter exchange | `indexing.dlx` | Receives exhausted indexing messages after retries |
| Indexing Dead-letter queue | `indexing.dlq` | Stores indexing messages that failed after retries |
| Indexing Dead-letter routing key | `indexing.dlq.routingkey` | Routes failed indexing messages to `indexing.dlq` |
| Status exchange | `document.status.exchange` | Direct exchange receiving `DocumentStatusEvent` messages from all workers |
| Status queue | `document.status` | Durable queue consumed by `CapaDocAPI` (`DocumentStatusListener`) to update DB status |
| Status routing key | `document.status.routingkey` | Routes status events to `document.status` |
| Status Dead-letter exchange | `document.status.dlx` | Receives invalid or rejected `DocumentStatusEvent` messages |
| Status Dead-letter queue | `document.status.dlq` | Stores invalid `DocumentStatusEvent` payloads |
| Status Dead-letter routing key | `document.status.dlq.routingkey` | Routes invalid status messages to `document.status.dlq` |
| GenAI exchange | `genai.exchange` | Direct exchange receiving summarization jobs from `OcrWorker` |
| GenAI queue | `genai.queue` | Durable queue consumed by `GenAIWorker` |
| GenAI routing key | `genai.routingkey` | Routes messages from `genai.exchange` to `genai.queue` |
| GenAI Dead-letter exchange | `genai.dlx` | Receives rejected or exhausted GenAI messages |
| GenAI Dead-letter queue | `genai.dlq` | Stores failed or invalid `GenAiMessage` payloads |
| GenAI Dead-letter routing key | `genai.dlq.routingkey` | Routes failed GenAI messages to `genai.dlq` |
| Summary result exchange | `summary.result.exchange` | Direct exchange receiving generated summaries from `GenAIWorker` |
| Summary result queue | `summary.result.queue` | Durable queue consumed by `CapaDocAPI` (`DocumentSummaryListener`) |
| Summary result routing key | `summary.result.routingkey` | Routes summary results to `summary.result.queue` |
| Summary result Dead-letter exchange | `summary.result.dlx` | Receives invalid `SummaryResultMessage` payloads |
| Summary result Dead-letter queue | `summary.result.dlq` | Stores invalid summary result messages |
| Summary result Dead-letter routing key | `summary.result.dlq.routingkey` | Routes invalid summary messages to `summary.result.dlq` |

### OCR Configuration (`ocr.*`)

Configure the OCR Worker via environment variables in `.env` (or `OcrWorker/src/main/resources/application.yml`):

| Property | Environment Variable | Default | Description |
| :--- | :--- | :--- | :--- |
| `ocr.languages` | `OCR_LANGUAGES` | `deu+eng` | Tesseract language packs (`deu`, `eng`, `deu+eng`) |
| `ocr.dpi` | `OCR_DPI` | `300` | Ghostscript rasterization resolution in DPI |
| `ocr.timeout-per-page` | `OCR_TIMEOUT_PER_PAGE` | `60s` | Timeout per page / Ghostscript run |
| `ocr.tesseract-command` | `OCR_TESSERACT_COMMAND` | `tesseract` | Path or name of the Tesseract executable |
| `ocr.ghostscript-command` | `OCR_GHOSTSCRIPT_COMMAND` | `gs` | Path or name of the Ghostscript executable |
| `ocr.temp-dir` | `OCR_TEMP_DIR` | `/tmp/capadoc-ocr` | Base directory for temporary OCR working folders |
| `ocr.max-pages` | `OCR_MAX_PAGES` | `200` | Maximum allowed pages per PDF |
| `ocr.max-pdf-size-bytes` | `OCR_MAX_PDF_SIZE_BYTES` | `52428800` (50 MB) | Maximum allowed PDF byte size |

For component relationships and message flow, see
[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md),
[`docs/ELASTICSEARCH_INDEXING_AND_SEARCH.md`](docs/ELASTICSEARCH_INDEXING_AND_SEARCH.md),
[`docs/OCR_WORKER.md`](docs/OCR_WORKER.md),
[`docs/AI_WORKER.md`](docs/AI_WORKER.md),
[`docs/RUSTFS_OBJECT_STORAGE.md`](docs/RUSTFS_OBJECT_STORAGE.md), and
[`docs/OAUTH2_GOOGLE_LOGIN.md`](docs/OAUTH2_GOOGLE_LOGIN.md).

---

## 📡 API Endpoints

Base URL: `http://localhost:8081` (also proxied via nginx at `http://localhost/api/...`)

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `GET` | `/api/ping` | Health check endpoint |
| `GET` | `/api/documents` | Retrieve all documents |
| `GET` | `/api/documents/search?q=...&page=0&size=20` | Full-text search across `filename` and OCR `content` (also mapped at `/documents/search`) |
| `GET` | `/api/documents/{id}` | Retrieve a document by ID |
| `GET` | `/api/documents/{id}/download` | Download a PDF document from RustFS |
| `POST` | `/api/documents` | Upload a PDF document (`multipart/form-data`, also mapped at `/documents`) |
| `PUT` | `/api/documents/{id}` | Update document metadata (publishes `UPDATE_FILENAME` re-index event to Elasticsearch on rename) |
| `DELETE` | `/api/documents/{id}` | Delete a document from RustFS, PostgreSQL, and Elasticsearch (also mapped at `/documents/{id}`) |
| `POST` | `/api/links/create/{documentId}` | Create a password-protected, expiring share link for a document |
| `GET` | `/api/links/document/{documentId}` | List share links associated with a document |
| `GET` | `/api/links/{shortCode}?password=...` | Resolve shared document metadata (public endpoint) |
| `GET` | `/api/links/{shortCode}/download?password=...` | Download a shared PDF from RustFS (public endpoint) |
| `DELETE` | `/api/links/{id}` | Delete a share link |
| `GET` | `/api/user` | Return the currently authenticated Google OIDC user profile (also mapped at `/user`) |

---

## 🧪 API Testing with Bruno

A pre-configured Bruno collection is included in the repository:
- `01-Documents/Upload Document PDF.yml` (uploads `HelloWorld.pdf` as multipart/form-data)
- `01-Documents/Search Documents.yml` (`GET /api/documents/search?q=Hello&page=0&size=20`)
- `03-Cleanup/Delete Document.yml` (`DELETE /api/documents/{{documentId}}`)

1. Open the **[Bruno](https://www.usebruno.com/)** desktop application.
2. Select **Open Collection** and choose the directory:
   ```text
   CapaDocAPI/CapaDoc API Bruno
   ```
3. Make sure the services are running via Docker Compose (`http://localhost:8081`).
4. Select the environment or verify that `baseUrl` is set to `http://localhost:8081`.
5. Run the requests to test PDF upload, full-text search, and cleanup.

---

## 💻 Local Development (Without Docker for Backend / Workers)

If you prefer to run the Spring Boot API and Workers directly on your host machine:

1. **Start infrastructure services (PostgreSQL, RabbitMQ, RustFS, Elasticsearch, Ollama)**:
   ```bash
   docker compose up -d db rabbitmq rustfs elasticsearch ollama ollama-pull
   ```

2. **Run the backend API using the Maven wrapper**:
   ```bash
   cd CapaDocAPI
   ./mvnw spring-boot:run
   ```

3. **Run the OCR Worker locally** *(requires `tesseract-ocr`, `tesseract-ocr-deu`, `tesseract-ocr-eng`, and `ghostscript` installed on the host)*:
   ```bash
   cd OcrWorker
   ./mvnw spring-boot:run
   ```

4. **Run the Indexing Worker locally**:
   ```bash
   cd IndexWorker
   ./mvnw spring-boot:run
   ```

5. **Run the GenAI Worker locally**:
   ```bash
   cd GenAIWorker
   ./mvnw spring-boot:run
   ```

6. **Run unit & integration tests**:
   ```bash
   cd CapaDocAPI && ./mvnw test
   cd ../OcrWorker && ./mvnw test
   cd ../IndexWorker && ./mvnw test
   cd ../GenAIWorker && ./mvnw test
   cd ../CapaDocFrontend && npm test
   ```

---

## 🧪 Testing Strategy

CapaDoc follows a layered testing pyramid combining fast isolated unit tests, Spring Boot / native integration tests, automated end-to-end API tests in Bruno, and a Docker Compose CI smoke test:

| Layer | Scope & Tools | Location |
| :--- | :--- | :--- |
| **Unit Tests (Backend & Workers)** | Isolated tests with JUnit 5, Mockito, and `MockRestServiceServer` covering controllers, services, exception handling, retry/DLQ logic, chunking, and storage/search wrappers | `CapaDocAPI/src/test`, `OcrWorker/src/test`, `IndexWorker/src/test`, `GenAIWorker/src/test` |
| **Unit Tests (Frontend)** | Angular Vitest specs verifying app bootstrap, auth state management, and API helper logic | `CapaDocFrontend/src/app/**/*.spec.ts` |
| **Integration Tests** | `DocumentSummaryIntegrationTest` (`@SpringBootTest` + H2 PostgreSQL-mode + lightweight mock Ollama HTTP server verifying upload -> summary persistence -> `GET /documents/{id}`) and `TesseractOcrIntegrationTest` (real Ghostscript + Tesseract OCR on a generated PDF, skipped via JUnit `Assumptions` if host binaries are missing) | `CapaDocAPI/src/test/.../integration`, `OcrWorker/src/test/.../TesseractOcrIntegrationTest.java` |
| **End-to-End API Tests (Bruno)** | 14 chained HTTP requests with **47 automated `test()`/`expect()` assertions** covering full document CRUD, PDF upload, full-text search, GenAI summary verification, ShareLink creation/resolution/negative cases, and cleanup against the live Docker Compose stack | `CapaDocAPI/CapaDoc API Bruno` |
| **CI Pipeline & Smoke Test** | GitHub Actions workflow running `CapaDocAPI` Maven tests, full `docker compose up --build -d`, and a `/api/ping` readiness check on pull requests to `dev` | `.github/workflows/CI-Test-Docker-Check.yml` |

> **Note on Security during Local/Bruno Testing:** `SecurityConfig.java` intentionally permits `/documents/**`, `/api/documents/**`, `/links/**`, and `/api/links/**` and excludes them from CSRF checks for frictionless local and Bruno testing. The full OAuth2 BFF flow and `ownerSub` isolation remain active when logged in (details and production-hardening steps: [`docs/OAUTH2_GOOGLE_LOGIN.md`](docs/OAUTH2_GOOGLE_LOGIN.md)).

---

## 💡 Lessons Learned

- **Single Database Owner & Async Status Queue:** Isolating PostgreSQL exclusively in `CapaDocAPI` and reporting worker progress (`IN_PROGRESS`, `DONE`, `FAILED`) over `document.status` keeps all three workers stateless, horizontally scalable, and cleanly decoupled—at the cost of carefully designing idempotent, regression-safe status transitions.
- **Preventing Transaction/Queue Race Conditions:** Publishing RabbitMQ messages via `TransactionSynchronization.afterCommit()` ensures workers never consume a message before the corresponding PostgreSQL row is committed (or after a rollback).
- **Cross-Service JSON Serialization in Spring AMQP:** Because `CapaDocAPI`, `OcrWorker`, `IndexWorker`, and `GenAIWorker` define their own DTO packages, configuring `JacksonJavaTypeMapper.TypePrecedence.INFERRED` prevents `ClassNotFoundException` caused by producer `__TypeId__` headers.
- **Running LLMs Reliably on CPU-Only Hardware:** Small local models like `qwen2.5:1.5b` can enter repetition loops without strict generation bounds. Setting `num_predict=256`, `temperature=0.2`, `repeat_penalty=1.15`, and chunking long OCR texts keeps summaries compact and predictable in Docker without requiring GPUs or paid API keys.
- **Schema Evolution & PostgreSQL Enum Constraints:** Hibernate `ddl-auto=update` does not automatically update existing PostgreSQL `CHECK` constraints when new enum values (like `IN_PROGRESS`) are added. Using `DatabaseSchemaUpdater` bridged existing volumes, while Flyway/Liquibase migrations would be the cleaner production solution.
- **Preserving Indexed OCR Content on Rename:** Because `CapaDocAPI` does not duplicate full OCR text in PostgreSQL, renaming a document triggers an `UPDATE_FILENAME` event handled via an Elasticsearch partial update (`elasticsearchClient.update`), keeping search results in sync without re-running OCR.
- **Dev Ergonomics vs. Production Security:** Relaxing `SecurityConfig.java` for local Bruno tests greatly simplified reproducible API testing, but highlighted the importance of clearly separating dev/test profiles from production security defaults.

---

## 📌 Tracked Work & Repository References

- **GitHub Repository:** [https://github.com/Pascal07/SWEN3_Capa_Doc](https://github.com/Pascal07/SWEN3_Capa_Doc)
- **Issues & Kanban Tracking:** [https://github.com/Pascal07/SWEN3_Capa_Doc/issues](https://github.com/Pascal07/SWEN3_Capa_Doc/issues)
- **Pull Requests:** [https://github.com/Pascal07/SWEN3_Capa_Doc/pulls](https://github.com/Pascal07/SWEN3_Capa_Doc/pulls)
- **GitFlow Workflow:** Development follows `main` (releases), `dev` (integration), and sprint/feature branches merged via Pull Requests (`#14`–`#41`), with milestone tags `Sprint-1-Submission` through `Sprint-5-Submission`.
