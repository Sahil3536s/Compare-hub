-- =============================================================================
-- Flyway Migration V12: Laptop Catalogue & Structured Specifications
-- Preserves all existing products, smartphone_specs, merchant_offers, and price history.
-- =============================================================================

CREATE TABLE IF NOT EXISTS laptop_specs (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL UNIQUE,

    -- Identity & Canonical Deduplication
    canonical_key VARCHAR(255),
    model VARCHAR(150),
    model_number VARCHAR(100),
    product_generation VARCHAR(80),
    launch_year INTEGER,
    product_type VARCHAR(80),

    -- Processor
    processor_manufacturer VARCHAR(80),
    processor_model VARCHAR(150),
    processor_generation VARCHAR(80),
    cpu_cores INTEGER,
    performance_cores INTEGER,
    efficiency_cores INTEGER,
    base_frequency_ghz NUMERIC(4, 2),
    max_frequency_ghz NUMERIC(4, 2),

    -- Graphics
    gpu_manufacturer VARCHAR(80),
    gpu_model VARCHAR(150),
    gpu_type VARCHAR(40),
    gpu_memory_gb INTEGER,

    -- Memory & Storage
    ram_gb INTEGER,
    ram_type VARCHAR(40),
    ram_upgradeable BOOLEAN,
    max_ram_gb INTEGER,
    storage_gb INTEGER,
    storage_type VARCHAR(40),
    storage_interface VARCHAR(60),

    -- Display
    screen_size_inches NUMERIC(4, 2),
    display_resolution VARCHAR(80),
    display_technology VARCHAR(80),
    refresh_rate_hz INTEGER,
    brightness_nits INTEGER,
    touchscreen BOOLEAN,
    color_gamut VARCHAR(80),

    -- Battery & Physical
    battery_capacity_wh NUMERIC(5, 2),
    claimed_battery_life VARCHAR(100),
    battery_life_source VARCHAR(150),
    weight_kg NUMERIC(4, 2),
    dimensions VARCHAR(120),
    charging_power_w INTEGER,

    -- Connectivity & Ports
    wifi_standard VARCHAR(60),
    bluetooth_version VARCHAR(40),
    usb_a_ports INTEGER,
    usb_c_ports INTEGER,
    thunderbolt_ports INTEGER,
    hdmi_port VARCHAR(60),
    ethernet_port BOOLEAN,
    audio_jack BOOLEAN,
    sd_card_reader BOOLEAN,

    -- Software & Warranty
    operating_system VARCHAR(100),
    os_version VARCHAR(80),
    manufacturer_warranty VARCHAR(120),

    -- Provenance
    product_source VARCHAR(80),
    source_product_id VARCHAR(180),
    source_url VARCHAR(500),
    verification_status VARCHAR(40) DEFAULT 'UNVERIFIED' NOT NULL,
    last_verified_at TIMESTAMP WITH TIME ZONE,

    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,

    CONSTRAINT fk_laptop_specs_product FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_laptop_specs_canonical_key
    ON laptop_specs (canonical_key) WHERE canonical_key IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_laptop_specs_source_id
    ON laptop_specs (product_source, source_product_id)
    WHERE product_source IS NOT NULL AND source_product_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_laptop_specs_proc_mfg ON laptop_specs (processor_manufacturer);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_ram_gb ON laptop_specs (ram_gb);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_storage_gb ON laptop_specs (storage_gb);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_storage_type ON laptop_specs (storage_type);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_gpu_type ON laptop_specs (gpu_type);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_screen_size ON laptop_specs (screen_size_inches);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_refresh_rate ON laptop_specs (refresh_rate_hz);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_os ON laptop_specs (operating_system);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_weight ON laptop_specs (weight_kg);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_touchscreen ON laptop_specs (touchscreen);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_launch_year ON laptop_specs (launch_year);
CREATE INDEX IF NOT EXISTS idx_laptop_specs_model ON laptop_specs (model);
