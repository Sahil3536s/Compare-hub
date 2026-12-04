-- Flyway Migration: V15__email_verification_tokens_and_unsubscribe.sql
-- Adds hashed single-use email verification tokens, resend rate-limit tracking,
-- unsubscribe token hashing, and delivery retry/failure metadata on alert events.

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS email_verified_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS last_verification_sent_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS verification_send_count_hour INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS verification_window_start TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS unsubscribe_token_hash VARCHAR(64);

CREATE UNIQUE INDEX IF NOT EXISTS idx_users_unsubscribe_token_hash
    ON users (unsubscribe_token_hash) WHERE unsubscribe_token_hash IS NOT NULL;

CREATE TABLE IF NOT EXISTS email_verification_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_email_verification_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_email_verification_user_created
    ON email_verification_tokens (user_id, created_at DESC);

ALTER TABLE price_alert_events
    ADD COLUMN IF NOT EXISTS retry_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS failure_reason VARCHAR(500);
