package at.capadoc.indexworker.service;

import java.time.LocalDateTime;

public interface DocumentIndexService {

    void indexDocument(Long documentId, String filename, String content, LocalDateTime uploadedAt);

    void updateDocumentFilename(Long documentId, String filename);

    void deleteDocument(Long documentId);
}
