CREATE TABLE security_email_outbox (
    event_id UUID PRIMARY KEY,
    account_id BIGINT NOT NULL,
    recipient VARCHAR(320) NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    publish_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    publish_attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    claim_token UUID,
    claim_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    CONSTRAINT security_email_outbox_status CHECK (publish_status IN ('PENDING', 'CLAIMED', 'PUBLISHED')),
    CONSTRAINT security_email_event_type CHECK (event_type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET')),
    CONSTRAINT security_email_token_intent UNIQUE (event_type, token_hash)
);

CREATE INDEX idx_security_email_pending ON security_email_outbox (next_attempt_at, created_at)
    WHERE publish_status <> 'PUBLISHED';

CREATE TABLE security_email_secrets (
    event_id UUID PRIMARY KEY REFERENCES security_email_outbox(event_id) ON DELETE CASCADE,
    ciphertext BYTEA NOT NULL
);

CREATE TABLE security_email_delivery (
    event_id UUID PRIMARY KEY REFERENCES security_email_outbox(event_id) ON DELETE CASCADE,
    status VARCHAR(16) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT security_email_delivery_status CHECK (status IN ('SENDING', 'SENT', 'AMBIGUOUS', 'STALE'))
);
