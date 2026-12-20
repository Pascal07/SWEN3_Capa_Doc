package at.capadocapi.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IndexingUpdateMessage {

    public static final String ACTION_UPDATE_FILENAME = "UPDATE_FILENAME";

    private Long documentId;
    private String filename;
    private String action;

    public static IndexingUpdateMessage of(Long documentId, String filename) {
        return new IndexingUpdateMessage(documentId, filename, ACTION_UPDATE_FILENAME);
    }
}
