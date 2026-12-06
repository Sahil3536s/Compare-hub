-- =============================================================================
-- Flyway Migration V13: Merchant Offer Provenance & Verification Status
-- Preserves all existing merchant_offers and product_price_history records.
-- Quarantines dummyjson/OpenCommerce and demo/unverified seeded offers so
-- they are never presented as verified live Indian retailer prices.
-- =============================================================================

ALTER TABLE merchant_offers
    ADD COLUMN IF NOT EXISTS data_source VARCHAR(60) DEFAULT 'UNVERIFIED' NOT NULL;

ALTER TABLE merchant_offers
    ADD COLUMN IF NOT EXISTS verification_status VARCHAR(40) DEFAULT 'UNVERIFIED' NOT NULL;

ALTER TABLE merchant_offers
    ADD COLUMN IF NOT EXISTS is_verified BOOLEAN DEFAULT FALSE NOT NULL;

ALTER TABLE merchant_offers
    ADD COLUMN IF NOT EXISTS last_verified_at TIMESTAMP WITH TIME ZONE;

-- Reclassify OpenCommerce / DummyJSON offers (never a real Indian retailer)
UPDATE merchant_offers
SET data_source = 'DUMMYJSON',
    verification_status = 'UNVERIFIED',
    is_verified = FALSE
WHERE merchant ILIKE '%OpenCommerce%'
   OR product_url ILIKE '%dummyjson.com%';

-- Reclassify Demo Catalog / example.com offers
UPDATE merchant_offers
SET data_source = 'DEMO_CATALOG',
    verification_status = 'DEMO',
    is_verified = FALSE
WHERE merchant ILIKE '%Demo%'
   OR product_url ILIKE '%example.com%';

-- Reclassify legacy seeded retailer rows (no authorized live retailer API was connected)
UPDATE merchant_offers
SET data_source = 'SEEDED_LEGACY',
    verification_status = 'UNVERIFIED',
    is_verified = FALSE
WHERE verification_status = 'UNVERIFIED'
  AND data_source = 'UNVERIFIED';

CREATE INDEX IF NOT EXISTS idx_merchant_offers_verified
    ON merchant_offers (product_id, is_verified, verification_status);
