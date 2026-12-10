CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE support_policy_vectors (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    content text NOT NULL,
    metadata json,
    embedding vector(1536) NOT NULL
);

CREATE INDEX support_policy_vectors_index
    ON support_policy_vectors USING hnsw (embedding vector_cosine_ops);

CREATE UNIQUE INDEX support_policy_vectors_chunk_key
    ON support_policy_vectors ((metadata->>'contentHash'), (metadata->>'chunkIndex'));
