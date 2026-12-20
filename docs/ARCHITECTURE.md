# CapaDoc Architecture

This document describes the runtime architecture of CapaDoc, including the
RabbitMQ-based OCR, Elasticsearch indexing, local GenAI summarization (Ollama),
asynchronous status reporting pipelines, and password-protected ShareLinks.
Detailed component documentation is available in:
- [Elasticsearch, Indexing-Worker & Full-Text Search](ELASTICSEARCH_INDEXING_AND_SEARCH.md)
- [OCR-Worker (Ghostscript + Tesseract)](OCR_WORKER.md)
- [GenAI-Worker (Ollama)](AI_WORKER.md)
- [RustFS Object Storage](RUSTFS_OBJECT_STORAGE.md)
- [OAuth2 & Google Login](OAUTH2_GOOGLE_LOGIN.md)

## System overview

> **Database Access Rule:** Only the Spring Boot REST-Server (`CapaDocAPI`) has a connection to PostgreSQL. All background workers (`OcrWorker`, `IndexWorker`, `GenAIWorker`) are stateless with respect to PostgreSQL and report status transitions (`IN_PROGRESS`, `DONE`, `FAILED`) back to `CapaDocAPI` via the `document.status` queue.

```mermaid
flowchart LR
    Browser[Angular Frontend] -->|HTTP / API requests| API[Spring Boot API]
    ShareUI[Public SharePage\n/share/:shortCode] -->|GET /api/links/shortCode\n+ download| API
    API --> DB[(PostgreSQL\nDocuments & ShareLinks)]
    API -->|upload / download PDF| RustFS[(RustFS S3 Bucket)]
    API -->|publish JSON OCR job| Exchange[ocr.exchange]
    Exchange -->|ocr.routingkey| Queue[(ocr.queue)]
    Queue --> Worker["OCR Worker\n(Ghostscript + Tesseract)"]
    Worker -->|download PDF| RustFS
    Worker -->|publish IndexingMessage| IdxExchange[indexing.exchange]
    IdxExchange -->|indexing.routingkey| IdxQueue[(indexing.queue)]
    Worker -->|publish GenAiMessage| GenEx[genai.exchange]
    GenEx -->|genai.routingkey| GenQ[(genai.queue)]
    Worker -->|DocumentStatusEvent\nstage=OCR| StatusEx[document.status.exchange]
    IdxQueue --> IdxWorker["Index Worker"]
    IdxWorker -->|index / update filename / delete| ES[(Elasticsearch)]
    IdxWorker -->|DocumentStatusEvent\nstage=INDEXING| StatusEx
    GenQ --> GenWorker["GenAI Worker"]
    GenWorker -->|POST /api/generate| Ollama["Ollama\n(qwen2.5:1.5b)"]
    GenWorker -->|SummaryResultMessage| SumEx[summary.result.exchange]
    SumEx -->|summary.result.routingkey| SumQ[(summary.result.queue)]
    SumQ -->|DocumentSummaryListener| API
    GenWorker -->|DocumentStatusEvent\nstage=SUMMARY| StatusEx
    StatusEx -->|document.status.routingkey| StatusQ[(document.status)]
    StatusQ -->|DocumentStatusListener| API
    API -->|multi_match search| ES
    API -. publish DELETE / UPDATE_FILENAME .-> IdxExchange
    Queue -. rejected / exhausted retries .-> DLX[ocr.dlx]
    DLX -->|ocr.dlq.routingkey| DLQ[(ocr.dlq)]
    IdxQueue -. exhausted retries .-> IdxDLX[indexing.dlx]
    IdxDLX -->|indexing.dlq.routingkey| IdxDLQ[(indexing.dlq)]
    GenQ -. invalid / exhausted retries .-> GenDLX[genai.dlx]
    GenDLX -->|genai.dlq.routingkey| GenDLQ[(genai.dlq)]
    SumQ -. invalid summary .-> SumDLX[summary.result.dlx]
    SumDLX -->|summary.result.dlq.routingkey| SumDLQ[(summary.result.dlq)]
    StatusQ -. invalid status message .-> StatusDLX[document.status.dlx]
    StatusDLX -->|document.status.dlq.routingkey| StatusDLQ[(document.status.dlq)]
```

## Components

| Component | Responsibility | Docker Compose service |
| :--- | :--- | :--- |
| Angular Frontend | User interface, PDF upload with validation, full-text search UI, AI summary ETA countdown, ShareLink management & public share view | `frontend` |
| Spring Boot API | REST API, sole PostgreSQL owner, S3 upload/download, full-text search, status & summary listeners, ShareLinks (BCrypt + expiry), Google OAuth2 BFF | `api` |
| PostgreSQL | Persistent document metadata, processing statuses (`ocrStatus`, `indexStatus`, `summaryStatus`, `errorMessage`), AI `summary`, and `share_links` (`m:n` via `document_share_links`) | `db` |
| RustFS | S3-compatible object storage for PDF binaries (`documents` bucket) | `rustfs` |
| RabbitMQ | Durable message transport, dead-letter exchanges/queues, and management UI | `rabbitmq` |
| OCR Worker | Downloads PDF from RustFS, runs Ghostscript + Tesseract OCR, publishes to `indexing.queue`, `genai.queue`, and `document.status` | `ocr-worker` |
| Index Worker | Consumes `indexing.queue`, indexes/updates filename/deletes documents in Elasticsearch, publishes status to `document.status` | `index-worker` |
| GenAI Worker | Consumes `genai.queue`, calls local Ollama (`qwen2.5:1.5b`) with chunking for long texts, publishes results to `summary.result.queue` and status to `document.status` | `genai-worker` |
| Ollama & Model Pull | Local CPU-only LLM server serving `qwen2.5:1.5b` (auto-downloaded via one-shot `ollama-pull` container) | `ollama`, `ollama-pull` |
| Elasticsearch | Single-node full-text search index (`documents`) | `elasticsearch` |
| Kibana *(optional)* | Web UI for inspecting Elasticsearch indices (`--profile tools`) | `kibana` |

## End-to-End Message & Status Flow

1. **Upload:** A PDF document is uploaded through the frontend/API (`POST /api/documents` or `POST /documents`).
2. **Storage & OCR Job:** The API uploads the PDF to RustFS (`documents/<id>.pdf`), saves metadata with `ocrStatus = PENDING`, `indexStatus = PENDING`, and `summaryStatus = PENDING` in PostgreSQL, and publishes an `OcrMessage` (`documentId`, `storageKey`, `filename`, `contentType`, `uploadedAt`) after transaction commit (`afterCommit()`) to `ocr.exchange` (`ocr.routingkey` -> `ocr.queue`).
3. **OCR Execution:** The OCR Worker consumes `OcrMessage` from `ocr.queue`, sends `DocumentStatusEvent(stage=OCR, status=IN_PROGRESS)` to `document.status`, downloads the PDF from RustFS, renders pages to PNG via Ghostscript (`gs`), and extracts text page-by-page via Tesseract (`tesseract -l deu+eng`).
4. **Indexing Job, GenAI Job & OCR Status:** On success, the OCR Worker **first** publishes `IndexingMessage` (`documentId`, `storageKey`, `filename`, `extractedText`, `uploadedAt`, `processedAt`) to `indexing.exchange` and `GenAiMessage` (`documentId`, `filename`, `extractedText`) to `genai.exchange`, and **then** publishes `DocumentStatusEvent(stage=OCR, status=DONE)` to `document.status`. On permanent or exhausted transient errors, it publishes `DocumentStatusEvent(stage=OCR, status=FAILED, errorMessage=...)`.
5. **Elasticsearch Indexing & Indexing Status:** The Index Worker consumes `IndexingMessage` from `indexing.queue`, sends `DocumentStatusEvent(stage=INDEXING, status=IN_PROGRESS)` to `document.status`, writes the document to Elasticsearch index `documents` with `_id = documentId`, and **then** sends `DocumentStatusEvent(stage=INDEXING, status=DONE)` to `document.status` (or `FAILED` with `errorMessage` on failure).
6. **GenAI Summarization & Persistence:** The GenAI Worker consumes `GenAiMessage` from `genai.queue`, sends `DocumentStatusEvent(stage=SUMMARY, status=IN_PROGRESS)`, calls Ollama `POST /api/generate` (with chunking & merge for texts exceeding `GENAI_MAX_TEXT_LENGTH`), publishes `SummaryResultMessage(documentId, summary)` to `summary.result.queue`, and emits `DocumentStatusEvent(stage=SUMMARY, status=DONE)`. `DocumentSummaryListener` in `CapaDocAPI` consumes `summary.result.queue` and persists `summary` and `summaryStatus = DONE` in PostgreSQL.
7. **Centralized Status Update in REST-Server:** `DocumentStatusListener` in `CapaDocAPI` consumes `document.status` and calls `DocumentStatusServiceImpl.updateDocumentStatus(...)` inside a `@Transactional` boundary. Status updates are idempotent and regression-safe (`DONE` is never overwritten by delayed `IN_PROGRESS` or `FAILED` messages; missing/deleted documents are logged and acknowledged; invalid payloads are routed to `document.status.dlq`).
8. **Full-Text Search, Rename & Deletion:** Search runs via `GET /api/documents/search?q=...&page=0&size=20`. On `PUT /api/documents/{id}` with a changed filename, the API publishes an `IndexingUpdateMessage` (`action = "UPDATE_FILENAME"`) after commit; `IndexWorker` performs a partial Elasticsearch update (`doc: { filename }`) so the OCR `content` is preserved. On `DELETE /api/documents/{id}`, the API deletes the PDF in RustFS, clears `share_links` associations, deletes the row in PostgreSQL, and publishes an `IndexingDeleteMessage` (`action = "DELETE"`) to `indexing.queue`.
9. **Password-Protected ShareLinks (Additional Use Case):** Authenticated owners create time-limited, BCrypt-protected share links (`POST /api/links/create/{documentId}`) generating a unique 8-character `shortCode`. External recipients resolve metadata (`GET /api/links/{shortCode}?password=...`) or download the PDF directly from RustFS (`GET /api/links/{shortCode}/download?password=...`) via the public Angular `SharePage` (`/share/:shortCode`).
