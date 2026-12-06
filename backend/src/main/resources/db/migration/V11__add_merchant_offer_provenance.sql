-- Migration V11: Preserve source classification for merchant offers

ALTER TABLE merchant_offers
    ADD COLUMN IF NOT EXISTS data_source VARCHAR(30) NOT NULL DEFAULT 'UNKNOWN';

ALTER TABLE merchant_offers
    ADD COLUMN IF NOT EXISTS is_live BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE merchant_offers
    ADD COLUMN IF NOT EXISTS provenance VARCHAR(50) NOT NULL DEFAULT 'UNVERIFIED';

CREATE INDEX IF NOT EXISTS idx_merchant_offers_provenance
    ON merchant_offers (product_id, is_live, data_source);