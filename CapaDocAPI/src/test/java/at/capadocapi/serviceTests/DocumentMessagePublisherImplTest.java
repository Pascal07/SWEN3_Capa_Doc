package at.capadocapi.serviceTests;

import at.capadocapi.exception.QueuePublishException;
import at.capadocapi.model.ProcessingStage;
import at.capadocapi.model.dto.DocumentStatusEvent;
import at.capadocapi.model.dto.IndexingDeleteMessage;
import at.capadocapi.model.dto.IndexingUpdateMessage;
import at.capadocapi.model.dto.OcrMessage;
import at.capadocapi.service.DocumentMessagePublisherImpl;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class DocumentMessagePublisherImplTest {

    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final DocumentMessagePublisherImpl publisher =
            new DocumentMessagePublisherImpl(rabbitTemplate, "documents.exchange", "documents.routing-key");

    @Test
    void publishOcrMessage_sendsMessageToConfiguredExchangeAndRoutingKey() {
        OcrMessage message = message();

        publisher.publishOcrMessage(message);

        verify(rabbitTemplate).convertAndSend("documents.exchange", "documents.routing-key", message);
    }

    @Test
    void publishOcrMessage_whenRabbitTemplateFails_wrapsException() {
        OcrMessage message = message();
        AmqpException cause = new AmqpException("broker unavailable");
        doThrow(cause).when(rabbitTemplate)
                .convertAndSend("documents.exchange", "documents.routing-key", message);

        assertThatThrownBy(() -> publisher.publishOcrMessage(message))
                .isInstanceOf(QueuePublishException.class)
                .hasMessageContaining("document 12")
                .hasCause(cause);
    }

    private OcrMessage message() {
        return new OcrMessage(12L, "report.pdf", "application/pdf", LocalDateTime.of(2026, 1, 1, 10, 0));
    }

    @Test
    void publishDeleteIndexMessage_sendsDeleteEventToIndexingExchange() {
        publisher.publishDeleteIndexMessage(42L);

        verify(rabbitTemplate).convertAndSend(
                "indexing.exchange",
                "indexing.routingkey",
                IndexingDeleteMessage.of(42L)
        );
    }

    @Test
    void publishUpdateIndexFilenameMessage_sendsUpdateFilenameEventToIndexingExchange() {
        publisher.publishUpdateIndexFilenameMessage(42L, "renamed.pdf");

        verify(rabbitTemplate).convertAndSend(
                "indexing.exchange",
                "indexing.routingkey",
                IndexingUpdateMessage.of(42L, "renamed.pdf")
        );
    }

    @Test
    void publishUpdateIndexFilenameMessage_whenRabbitTemplateFails_wrapsException() {
        AmqpException cause = new AmqpException("broker unavailable");
        doThrow(cause).when(rabbitTemplate).convertAndSend(
                "indexing.exchange",
                "indexing.routingkey",
                IndexingUpdateMessage.of(42L, "renamed.pdf")
        );

        assertThatThrownBy(() -> publisher.publishUpdateIndexFilenameMessage(42L, "renamed.pdf"))
                .isInstanceOf(QueuePublishException.class)
                .hasMessageContaining("document 42")
                .hasCause(cause);
    }

    @Test
    void publishInvalidStatusEventToDlq_sendsInvalidPayloadToStatusDlx() {
        DocumentStatusEvent invalidEvent = DocumentStatusEvent.builder()
                .documentId(null)
                .stage(ProcessingStage.OCR)
                .build();

        publisher.publishInvalidStatusEventToDlq(invalidEvent);

        verify(rabbitTemplate).convertAndSend(
                "document.status.dlx",
                "document.status.dlq.routingkey",
                invalidEvent
        );
    }
}
