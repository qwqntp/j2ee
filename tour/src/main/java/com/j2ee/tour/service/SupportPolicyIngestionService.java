package com.j2ee.tour.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

@Service
@Slf4j
@ConditionalOnProperty(prefix = "app.support", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupportPolicyIngestionService {

    public enum IngestionOutcome {
        INGESTED, SKIPPED
    }

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final Resource policyResource;
    private final boolean supportEnabled;

    public SupportPolicyIngestionService(
            VectorStore vectorStore,
            JdbcTemplate jdbcTemplate,
            @Value("${app.support.policy-location}") Resource policyResource,
            @Value("${app.support.enabled:true}") boolean supportEnabled) {
        this.vectorStore = vectorStore;
        this.jdbcTemplate = jdbcTemplate;
        this.policyResource = policyResource;
        this.supportEnabled = supportEnabled;
    }

    @Transactional
    public IngestionOutcome ingest() {
        if (!supportEnabled) {
            return IngestionOutcome.SKIPPED;
        }
        String hash = contentHash(policyResource);
        Long count = jdbcTemplate.queryForObject(
                "select count(*) from support_policy_vectors where metadata->>'contentHash' = ?",
                Long.class, hash);
        if (count != null && count > 0) {
            return IngestionOutcome.SKIPPED;
        }
        List<Document> chunks = readAndSplit(policyResource);
        if (chunks.isEmpty()) {
            throw new IllegalStateException("Policy document contains no text");
        }
        for (int i = 0; i < chunks.size(); i++) {
            var metadata = chunks.get(i).getMetadata();
            metadata.put("source", "policy.docx");
            metadata.put("contentHash", hash);
            metadata.put("chunkIndex", i);
        }
        // Add before delete: a failed embedding leaves the old policy intact.
        vectorStore.add(chunks);
        jdbcTemplate.update(
                "delete from support_policy_vectors where metadata->>'source' = 'policy.docx' "
                        + "and metadata->>'contentHash' IS DISTINCT FROM ?",
                hash);
        return IngestionOutcome.INGESTED;
    }

    List<Document> readAndSplit(Resource resource) {
        return new TokenTextSplitter().apply(new TikaDocumentReader(resource).get());
    }

    private String contentHash(Resource resource) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = resource.getInputStream()) {
                digest.update(input.readAllBytes());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Failed to hash policy document", ex);
        }
    }
}
