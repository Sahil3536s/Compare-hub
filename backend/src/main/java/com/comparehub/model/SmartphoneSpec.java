package com.comparehub.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "smartphone_specs", indexes = {
    @Index(name = "idx_smartphone_specs_ram_gb", columnList = "ram_gb"),
    @Index(name = "idx_smartphone_specs_storage_gb", columnList = "storage_gb"),
    @Index(name = "idx_smartphone_specs_five_g", columnList = "five_g_support"),
    @Index(name = "idx_smartphone_specs_display_tech", columnList = "display_technology"),
    @Index(name = "idx_smartphone_specs_refresh_rate", columnList = "refresh_rate_hz"),
    @Index(name = "idx_smartphone_specs_battery", columnList = "battery_capacity_mah"),
    @Index(name = "idx_smartphone_specs_launch_year", columnList = "launch_year"),
    @Index(name = "idx_smartphone_specs_os", columnList = "operating_system"),
    @Index(name = "idx_smartphone_specs_model", columnList = "model")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SmartphoneSpec {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, unique = true)
    private Product product;

    // Product Identity & Canonical Deduplication
    @Size(max = 255)
    @Column(name = "canonical_key", length = 255)
    private String canonicalKey;

    @Size(max = 150)
    @Column(length = 150)
    private String model;

    @Size(max = 100)
    @Column(name = "model_number", length = 100)
    private String modelNumber;

    @Size(max = 100)
    @Column(length = 100)
    private String variant;

    @Size(max = 30)
    @Column(length = 30)
    private String ram;

    @Column(name = "ram_gb")
    private Integer ramGb;

    @Size(max = 30)
    @Column(length = 30)
    private String storage;

    @Column(name = "storage_gb")
    private Integer storageGb;

    @Size(max = 80)
    @Column(length = 80)
    private String color;

    @Size(max = 30)
    @Column(name = "network_type", length = 30)
    private String networkType;

    @Size(max = 120)
    @Column(length = 120)
    private String sku;

    // Display
    @Column(name = "display_size_inches", precision = 4, scale = 2)
    private BigDecimal displaySizeInches;

    @Size(max = 80)
    @Column(name = "display_resolution", length = 80)
    private String displayResolution;

    @Size(max = 80)
    @Column(name = "display_technology", length = 80)
    private String displayTechnology;

    @Column(name = "refresh_rate_hz")
    private Integer refreshRateHz;

    @Column(name = "peak_brightness_nits")
    private Integer peakBrightnessNits;

    // Performance
    @Size(max = 150)
    @Column(length = 150)
    private String processor;

    @Size(max = 150)
    @Column(length = 150)
    private String chipset;

    @Size(max = 255)
    @Column(name = "cpu_details", length = 255)
    private String cpuDetails;

    @Size(max = 150)
    @Column(length = 150)
    private String gpu;

    // Camera
    @Size(max = 255)
    @Column(name = "rear_camera", length = 255)
    private String rearCamera;

    @Size(max = 150)
    @Column(name = "front_camera", length = 150)
    private String frontCamera;

    @Size(max = 150)
    @Column(name = "video_recording", length = 150)
    private String videoRecording;

    // Battery
    @Column(name = "battery_capacity_mah")
    private Integer batteryCapacityMah;

    @Column(name = "wired_charging_w")
    private Integer wiredChargingW;

    @Column(name = "wireless_charging")
    private Boolean wirelessCharging;

    @Column(name = "wireless_charging_w")
    private Integer wirelessChargingW;

    // Software & Connectivity
    @Size(max = 100)
    @Column(name = "operating_system", length = 100)
    private String operatingSystem;

    @Column(name = "five_g_support")
    private Boolean fiveGSupport;

    @Size(max = 80)
    @Column(name = "wifi_spec", length = 80)
    private String wifiSpec;

    @Size(max = 60)
    @Column(name = "bluetooth_spec", length = 60)
    private String bluetoothSpec;

    @Column(name = "nfc")
    private Boolean nfc;

    @Size(max = 60)
    @Column(name = "usb_type", length = 60)
    private String usbType;

    // Additional Information & Provenance
    @Column(name = "launch_year")
    private Integer launchYear;

    @Column(name = "launch_date")
    private LocalDate launchDate;

    @Size(max = 120)
    @Column(length = 120)
    private String dimensions;

    @Column(name = "weight_grams")
    private Integer weightGrams;

    @Size(max = 60)
    @Column(name = "water_resistance", length = 60)
    private String waterResistance;

    @Size(max = 80)
    @Column(name = "product_source", length = 80)
    private String productSource;

    @Size(max = 180)
    @Column(name = "source_product_id", length = 180)
    private String sourceProductId;

    @Size(max = 40)
    @Column(name = "verification_status", nullable = false, length = 40)
    @Builder.Default
    private String verificationStatus = "UNVERIFIED";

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
