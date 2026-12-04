package com.comparehub.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "laptop_specs", indexes = {
    @Index(name = "idx_laptop_specs_proc_mfg", columnList = "processor_manufacturer"),
    @Index(name = "idx_laptop_specs_ram_gb", columnList = "ram_gb"),
    @Index(name = "idx_laptop_specs_storage_gb", columnList = "storage_gb"),
    @Index(name = "idx_laptop_specs_storage_type", columnList = "storage_type"),
    @Index(name = "idx_laptop_specs_gpu_type", columnList = "gpu_type"),
    @Index(name = "idx_laptop_specs_screen_size", columnList = "screen_size_inches"),
    @Index(name = "idx_laptop_specs_refresh_rate", columnList = "refresh_rate_hz"),
    @Index(name = "idx_laptop_specs_os", columnList = "operating_system"),
    @Index(name = "idx_laptop_specs_weight", columnList = "weight_kg"),
    @Index(name = "idx_laptop_specs_touchscreen", columnList = "touchscreen"),
    @Index(name = "idx_laptop_specs_launch_year", columnList = "launch_year"),
    @Index(name = "idx_laptop_specs_model", columnList = "model")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LaptopSpec {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, unique = true)
    private Product product;

    // Identity
    @Size(max = 255)
    @Column(name = "canonical_key", length = 255)
    private String canonicalKey;

    @Size(max = 150)
    @Column(length = 150)
    private String model;

    @Size(max = 100)
    @Column(name = "model_number", length = 100)
    private String modelNumber;

    @Size(max = 80)
    @Column(name = "product_generation", length = 80)
    private String productGeneration;

    @Column(name = "launch_year")
    private Integer launchYear;

    @Size(max = 80)
    @Column(name = "product_type", length = 80)
    private String productType;

    // Processor
    @Size(max = 80)
    @Column(name = "processor_manufacturer", length = 80)
    private String processorManufacturer;

    @Size(max = 150)
    @Column(name = "processor_model", length = 150)
    private String processorModel;

    @Size(max = 80)
    @Column(name = "processor_generation", length = 80)
    private String processorGeneration;

    @Column(name = "cpu_cores")
    private Integer cpuCores;

    @Column(name = "performance_cores")
    private Integer performanceCores;

    @Column(name = "efficiency_cores")
    private Integer efficiencyCores;

    @Column(name = "base_frequency_ghz", precision = 4, scale = 2)
    private BigDecimal baseFrequencyGhz;

    @Column(name = "max_frequency_ghz", precision = 4, scale = 2)
    private BigDecimal maxFrequencyGhz;

    // Graphics
    @Size(max = 80)
    @Column(name = "gpu_manufacturer", length = 80)
    private String gpuManufacturer;

    @Size(max = 150)
    @Column(name = "gpu_model", length = 150)
    private String gpuModel;

    @Size(max = 40)
    @Column(name = "gpu_type", length = 40)
    private String gpuType;

    @Column(name = "gpu_memory_gb")
    private Integer gpuMemoryGb;

    // Memory & Storage
    @Column(name = "ram_gb")
    private Integer ramGb;

    @Size(max = 40)
    @Column(name = "ram_type", length = 40)
    private String ramType;

    @Column(name = "ram_upgradeable")
    private Boolean ramUpgradeable;

    @Column(name = "max_ram_gb")
    private Integer maxRamGb;

    @Column(name = "storage_gb")
    private Integer storageGb;

    @Size(max = 40)
    @Column(name = "storage_type", length = 40)
    private String storageType;

    @Size(max = 60)
    @Column(name = "storage_interface", length = 60)
    private String storageInterface;

    // Display
    @Column(name = "screen_size_inches", precision = 4, scale = 2)
    private BigDecimal screenSizeInches;

    @Size(max = 80)
    @Column(name = "display_resolution", length = 80)
    private String displayResolution;

    @Size(max = 80)
    @Column(name = "display_technology", length = 80)
    private String displayTechnology;

    @Column(name = "refresh_rate_hz")
    private Integer refreshRateHz;

    @Column(name = "brightness_nits")
    private Integer brightnessNits;

    @Column(name = "touchscreen")
    private Boolean touchscreen;

    @Size(max = 80)
    @Column(name = "color_gamut", length = 80)
    private String colorGamut;

    // Battery & Physical
    @Column(name = "battery_capacity_wh", precision = 5, scale = 2)
    private BigDecimal batteryCapacityWh;

    @Size(max = 100)
    @Column(name = "claimed_battery_life", length = 100)
    private String claimedBatteryLife;

    @Size(max = 150)
    @Column(name = "battery_life_source", length = 150)
    private String batteryLifeSource;

    @Column(name = "weight_kg", precision = 4, scale = 2)
    private BigDecimal weightKg;

    @Size(max = 120)
    @Column(length = 120)
    private String dimensions;

    @Column(name = "charging_power_w")
    private Integer chargingPowerW;

    // Connectivity & Ports
    @Size(max = 60)
    @Column(name = "wifi_standard", length = 60)
    private String wifiStandard;

    @Size(max = 40)
    @Column(name = "bluetooth_version", length = 40)
    private String bluetoothVersion;

    @Column(name = "usb_a_ports")
    private Integer usbAPorts;

    @Column(name = "usb_c_ports")
    private Integer usbCPorts;

    @Column(name = "thunderbolt_ports")
    private Integer thunderboltPorts;

    @Size(max = 60)
    @Column(name = "hdmi_port", length = 60)
    private String hdmiPort;

    @Column(name = "ethernet_port")
    private Boolean ethernetPort;

    @Column(name = "audio_jack")
    private Boolean audioJack;

    @Column(name = "sd_card_reader")
    private Boolean sdCardReader;

    // Software & Warranty
    @Size(max = 100)
    @Column(name = "operating_system", length = 100)
    private String operatingSystem;

    @Size(max = 80)
    @Column(name = "os_version", length = 80)
    private String osVersion;

    @Size(max = 120)
    @Column(name = "manufacturer_warranty", length = 120)
    private String manufacturerWarranty;

    // Provenance
    @Size(max = 80)
    @Column(name = "product_source", length = 80)
    private String productSource;

    @Size(max = 180)
    @Column(name = "source_product_id", length = 180)
    private String sourceProductId;

    @Size(max = 500)
    @Column(name = "source_url", length = 500)
    private String sourceUrl;

    @Size(max = 40)
    @Column(name = "verification_status", nullable = false, length = 40)
    @Builder.Default
    private String verificationStatus = "UNVERIFIED";

    @Column(name = "last_verified_at")
    private Instant lastVerifiedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private Instant updatedAt = Instant.now();

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (verificationStatus == null || verificationStatus.isBlank()) {
            verificationStatus = "UNVERIFIED";
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
