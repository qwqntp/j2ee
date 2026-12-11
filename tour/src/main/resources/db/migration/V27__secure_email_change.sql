ALTER TABLE accounts ADD COLUMN pending_email VARCHAR(255);

ALTER TABLE auth_tokens DROP CONSTRAINT ck_auth_token_type;
ALTER TABLE auth_tokens ADD CONSTRAINT ck_auth_token_type CHECK
    (token_type IN ('PASSWORD_RESET', 'EMAIL_VERIFICATION', 'EMAIL_CHANGE_PROOF', 'EMAIL_CHANGE'));

ALTER TABLE security_email_outbox DROP CONSTRAINT security_email_event_type;
ALTER TABLE security_email_outbox DROP CONSTRAINT security_email_token_shape;
ALTER TABLE security_email_outbox ADD CONSTRAINT security_email_event_type CHECK
    (event_type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET', 'PASSWORD_CHANGED',
                    'EMAIL_CHANGE_PROOF', 'EMAIL_CHANGE', 'EMAIL_CHANGED'));
ALTER TABLE security_email_outbox ADD CONSTRAINT security_email_token_shape CHECK
    ((event_type IN ('PASSWORD_CHANGED', 'EMAIL_CHANGED') AND token_hash IS NULL)
     OR (event_type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET', 'EMAIL_CHANGE_PROOF', 'EMAIL_CHANGE')
         AND token_hash IS NOT NULL));
