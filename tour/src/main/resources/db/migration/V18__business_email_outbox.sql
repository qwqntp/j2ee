CREATE TABLE business_email_outbox (
    event_id UUID PRIMARY KEY,
    event_key VARCHAR(160) NOT NULL UNIQUE,
    event_type VARCHAR(40) NOT NULL,
    recipient VARCHAR(320) NOT NULL,
    booking_code VARCHAR(100) NOT NULL,
    total_amount NUMERIC(19,2),
    publish_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    publish_attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    claim_token UUID,
    claim_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    CONSTRAINT business_email_publish_status CHECK (publish_status IN ('PENDING','CLAIMED','PUBLISHED'))
);

CREATE INDEX idx_business_email_outbox_pending
    ON business_email_outbox (next_attempt_at, created_at)
    WHERE publish_status <> 'PUBLISHED';

CREATE TABLE business_email_delivery (
    event_id UUID PRIMARY KEY REFERENCES business_email_outbox(event_id),
    status VARCHAR(16) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT business_email_delivery_status CHECK (status IN ('SENDING','SENT','AMBIGUOUS'))
);
