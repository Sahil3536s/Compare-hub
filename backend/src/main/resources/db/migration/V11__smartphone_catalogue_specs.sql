-- =============================================================================
-- Flyway Migration V11: Smartphone Catalogue & Structured Specifications
-- Preserves all existing products, merchant_offers, and product_price_history.
-- =============================================================================

CREATE TABLE IF NOT EXISTS smartphone_specs (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL UNIQUE,

    -- Product Identity & Canonical Deduplication
    canonical_key VARCHAR(255),
    model VARCHAR(150),
    model_number VARCHAR(100),
    variant VARCHAR(100),
    ram VARCHAR(30),
    ram_gb INTEGER,
    storage VARCHAR(30),
    storage_gb INTEGER,
    color VARCHAR(80),
    network_type VARCHAR(30),
    sku VARCHAR(120),

    -- Display
    display_size_inches NUMERIC(4, 2),
    display_resolution VARCHAR(80),
    display_technology VARCHAR(80),
    refresh_rate_hz INTEGER,
    peak_brightness_nits INTEGER,

    -- Performance
    processor VARCHAR(150),
    chipset VARCHAR(150),
    cpu_details VARCHAR(255),
    gpu VARCHAR(150),

    -- Camera
    rear_camera VARCHAR(255),
    front_camera VARCHAR(150),
    video_recording VARCHAR(150),

    -- Battery
    battery_capacity_mah INTEGER,
    wired_charging_w INTEGER,
    wireless_charging BOOLEAN,
    wireless_charging_w INTEGER,

    -- Software & Connectivity
    operating_system VARCHAR(100),
    five_g_support BOOLEAN,
    wifi_spec VARCHAR(80),
    bluetooth_spec VARCHAR(60),
    nfc BOOLEAN,
    usb_type VARCHAR(60),

    -- Additional Information & Provenance
    launch_year INTEGER,
    launch_date DATE,
    dimensions VARCHAR(120),
    weight_grams INTEGER,
    water_resistance VARCHAR(60),
    product_source VARCHAR(80),
    source_product_id VARCHAR(180),
    verification_status VARCHAR(40) DEFAULT 'UNVERIFIED' NOT NULL,

    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,

    CONSTRAINT fk_smartphone_specs_product FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE CASCADE
);

-- Indexes for deduplication, idempotent imports, and faceted smartphone queries
CREATE UNIQUE INDEX IF NOT EXISTS uk_smartphone_specs_canonical_key
    ON smartphone_specs (canonical_key) WHERE canonical_key IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_smartphone_specs_source_id
    ON smartphone_specs (product_source, source_product_id)
    WHERE product_source IS NOT NULL AND source_product_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_smartphone_specs_ram_gb ON smartphone_specs (ram_gb);
CREATE INDEX IF NOT EXISTS idx_smartphone_specs_storage_gb ON smartphone_specs (storage_gb);
CREATE INDEX IF NOT EXISTS idx_smartphone_specs_five_g ON smartphone_specs (five_g_support);
CREATE INDEX IF NOT EXISTS idx_smartphone_specs_display_tech ON smartphone_specs (display_technology);
CREATE INDEX IF NOT EXISTS idx_smartphone_specs_refresh_rate ON smartphone_specs (refresh_rate_hz);
CREATE INDEX IF NOT EXISTS idx_smartphone_specs_battery ON smartphone_specs (battery_capacity_mah);
CREATE INDEX IF NOT EXISTS idx_smartphone_specs_launch_year ON smartphone_specs (launch_year);
CREATE INDEX IF NOT EXISTS idx_smartphone_specs_os ON smartphone_specs (operating_system);
CREATE INDEX IF NOT EXISTS idx_smartphone_specs_model ON smartphone_specs (model);
