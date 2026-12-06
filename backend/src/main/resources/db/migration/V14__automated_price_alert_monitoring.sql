-- Flyway Migration: V14__automated_price_alert_monitoring.sql
-- Adds email verification / notification consent columns on users,
-- automated monitoring & trigger tracking columns on price_alerts,
-- and price_alert_events audit history table.

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS email_alerts_consent BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS push_alerts_consent BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE price_alerts
    ADD COLUMN IF NOT EXISTS alert_status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN IF NOT EXISTS preferred_merchant VARCHAR(100),
    ADD COLUMN IF NOT EXISTS last_checked_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS last_checked_price NUMERIC(12, 2),
    ADD COLUMN IF NOT EXISTS triggered_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS triggered_price NUMERIC(12, 2),
    ADD COLUMN IF NOT EXISTS triggered_merchant VARCHAR(100),
    ADD COLUMN IF NOT EXISTS triggered_product_url VARCHAR(2000),
    ADD COLUMN IF NOT EXISTS last_notified_price NUMERIC(12, 2),
    ADD COLUMN IF NOT EXISTS last_notified_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS notification_status VARCHAR(40) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN IF NOT EXISTS notification_error VARCHAR(500);

CREATE INDEX IF NOT EXISTS idx_price_alerts_active_product ON price_alerts (active, product_id);

CREATE TABLE IF NOT EXISTS price_alert_events (
    id BIGSERIAL PRIMARY KEY,
    alert_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    observed_price NUMERIC(12, 2),
    merchant VARCHAR(100),
    product_url VARCHAR(2000),
    channel VARCHAR(30),
    delivery_status VARCHAR(40),
    message VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_price_alert_events_alert FOREIGN KEY (alert_id) REFERENCES price_alerts (id) ON DELETE CASCADE,
    CONSTRAINT fk_price_alert_events_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_price_alert_events_alert_created ON price_alert_events (alert_id, created_at DESC);
