package at.capadocapi.service.Interfaces;

import at.capadocapi.model.dto.OcrMessage;

public interface DocumentMessagePublisher {
    void publishOcrMessage(OcrMessage message);

    default void publishDeleteIndexMessage(Long documentId) {
        // default no-op for backward compatibility
    }

    default void publishUpdateIndexFilenameMessage(Long documentId, String filename) {
        // default no-op for backward compatibility
    }

    default void publishInvalidStatusEventToDlq(Object invalidPayload) {
        // default no-op for backward compatibility
    }

    default void publishInvalidSummaryResultToDlq(Object invalidPayload) {
        // default no-op for backward compatibility
    }
}
