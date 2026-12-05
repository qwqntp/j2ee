ALTER TABLE security_email_outbox ALTER COLUMN token_hash DROP NOT NULL;
ALTER TABLE security_email_outbox DROP CONSTRAINT security_email_event_type;
ALTER TABLE security_email_outbox ADD CONSTRAINT security_email_event_type
    CHECK (event_type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET', 'PASSWORD_CHANGED'));
ALTER TABLE security_email_outbox ADD CONSTRAINT security_email_token_shape
    CHECK ((event_type = 'PASSWORD_CHANGED' AND token_hash IS NULL)
        OR (event_type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET') AND token_hash IS NOT NULL));
