package com.j2ee.tour.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

import static com.j2ee.tour.service.SupportPolicyIngestionService.IngestionOutcome.INGESTED;
import static com.j2ee.tour.service.SupportPolicyIngestionService.IngestionOutcome.SKIPPED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SupportPolicyIngestionServiceTest {

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final Resource resource = new ByteArrayResource(
            "Store policy".getBytes(StandardCharsets.UTF_8));

    @Test
    void skipsWhenTheSameContentHashIsAlreadyIngested() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), anyString()))
                .thenReturn(1L);
        SupportPolicyIngestionService service =
                new SupportPolicyIngestionService(vectorStore, jdbcTemplate, resource, true);

        var outcome = service.ingest();

        assertThat(outcome).isEqualTo(SKIPPED);
        verify(vectorStore, never()).add(any());
    }

    @Test
    void replacesOldPolicyChunksOnlyAfterTheNewOnesAreAdded() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), anyString()))
                .thenReturn(0L);
        SupportPolicyIngestionService service = spy(
                new SupportPolicyIngestionService(vectorStore, jdbcTemplate, resource, true));
        doReturn(List.of(new Document("first chunk"), new Document("second chunk")))
                .when(service).readAndSplit(any());

        var outcome = service.ingest();

        assertThat(outcome).isEqualTo(INGESTED);
        InOrder inOrder = inOrder(vectorStore, jdbcTemplate);
        inOrder.verify(vectorStore).add(any());
        inOrder.verify(jdbcTemplate).update(contains("delete from support_policy_vectors"), anyString());

        ArgumentCaptor<List<Document>> captor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).add(captor.capture());
        List<Document> added = captor.getValue();
        assertThat(added).hasSize(2);
        for (int i = 0; i < added.size(); i++) {
            var metadata = added.get(i).getMetadata();
            assertThat(metadata.get("source")).isEqualTo("policy.docx");
            assertThat((String) metadata.get("contentHash")).hasSize(64);
            assertThat(metadata.get("chunkIndex")).isEqualTo(i);
        }
    }

    @Test
    void embeddingFailureLeavesTheOldPolicyIntact() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), anyString()))
                .thenReturn(0L);
        SupportPolicyIngestionService service = spy(
                new SupportPolicyIngestionService(vectorStore, jdbcTemplate, resource, true));
        doReturn(List.of(new Document("first chunk"))).when(service).readAndSplit(any());
        doThrow(new RuntimeException("quota")).when(vectorStore).add(any());

        assertThatThrownBy(service::ingest)
                .isInstanceOf(RuntimeException.class)
                .hasMessage("quota");
        verify(jdbcTemplate, never()).update(contains("delete from support_policy_vectors"), anyString());
    }

    @Test
    void emptyPolicyDocumentIsRejectedBeforeAnyVectorWrite() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), anyString()))
                .thenReturn(0L);
        SupportPolicyIngestionService service = spy(
                new SupportPolicyIngestionService(vectorStore, jdbcTemplate, resource, true));
        doReturn(List.of()).when(service).readAndSplit(any());

        assertThatThrownBy(service::ingest)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Policy document contains no text");
        verify(vectorStore, never()).add(any());
        verify(jdbcTemplate, never()).update(contains("delete from support_policy_vectors"), anyString());
    }

    @Test
    void disabledSupportSkipsIngestion() {
        SupportPolicyIngestionService service =
                new SupportPolicyIngestionService(vectorStore, jdbcTemplate, resource, false);

        var outcome = service.ingest();

        assertThat(outcome).isEqualTo(SKIPPED);
        verifyNoInteractions(vectorStore, jdbcTemplate);
    }

    @Test
    void policyDocxIsReadableThroughTika() {
        Resource docx = new ClassPathResource("rag/store-policy.docx");
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), anyString()))
                .thenReturn(0L);
        SupportPolicyIngestionService service =
                new SupportPolicyIngestionService(vectorStore, jdbcTemplate, docx, true);

        var outcome = service.ingest();

        assertThat(outcome).isEqualTo(INGESTED);
        ArgumentCaptor<List<Document>> captor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).add(captor.capture());
        List<Document> chunks = captor.getValue();
        assertThat(chunks).isNotEmpty();
        String text = chunks.stream().map(Document::getText).collect(Collectors.joining("\n"));
        assertThat(text).contains("Store policy");
        for (int i = 0; i < chunks.size(); i++) {
            var metadata = chunks.get(i).getMetadata();
            assertThat(metadata.get("source")).isEqualTo("policy.docx");
            assertThat((String) metadata.get("contentHash")).hasSize(64);
            assertThat(metadata.get("chunkIndex")).isEqualTo(i);
        }
    }
}
