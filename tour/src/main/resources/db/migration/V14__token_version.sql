-- V14: invalidates access tokens after password, role or status changes.
ALTER TABLE accounts ADD COLUMN IF NOT EXISTS token_version INTEGER NOT NULL DEFAULT 0;
