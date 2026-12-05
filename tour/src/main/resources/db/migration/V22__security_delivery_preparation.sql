ALTER TABLE security_email_delivery DROP CONSTRAINT security_email_delivery_status;
ALTER TABLE security_email_delivery ADD CONSTRAINT security_email_delivery_status
    CHECK (status IN ('PREPARING', 'SENDING', 'SENT', 'AMBIGUOUS', 'STALE'));
ALTER TABLE security_email_delivery ADD COLUMN claim_token UUID;
ALTER TABLE security_email_delivery ADD COLUMN claim_until TIMESTAMPTZ;
