-- Flyway Migration: V16__email_unsubscribe_tokens.sql
-- Multi-token email unsubscribe ledger so delivering a new alert email never
-- invalidates unsubscribe links in previously delivered emails.

CREATE TABLE IF NOT EXISTS email_unsubscribe_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE,
    revoked_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_email_unsubscribe_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_email_unsubscribe_status CHECK (status IN ('ACTIVE', 'USED', 'REVOKED'))
);

CREATE INDEX IF NOT EXISTS idx_email_unsubscribe_user_status_expires
    ON email_unsubscribe_tokens (user_id, status, expires_at);

CREATE INDEX IF NOT EXISTS idx_email_unsubscribe_cleanup
    ON email_unsubscribe_tokens (status, expires_at, created_at);

-- Non-destructive migration of any existing single-slot users.unsubscribe_token_hash
-- into the multi-token table so prior delivered links remain valid.
INSERT INTO email_unsubscribe_tokens (user_id, token_hash, status, expires_at, created_at)
SELECT u.id,
       u.unsubscribe_token_hash,
       'ACTIVE',
       CURRENT_TIMESTAMP + INTERVAL '90' DAY,
       CURRENT_TIMESTAMP
FROM users u
WHERE u.unsubscribe_token_hash IS NOT NULL
  AND LENGTH(TRIM(u.unsubscribe_token_hash)) > 0
  AND NOT EXISTS (
      SELECT 1 FROM email_unsubscribe_tokens t WHERE t.token_hash = u.unsubscribe_token_hash
  );
