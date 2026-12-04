package com.comparehub.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SmartphoneCatalogueEntryDto {

    @NotBlank(message = "Product name is required")
    private String name;

    private String brand;
    private String imageUrl;

    // Identity
    private String model;
    private String modelNumber;
    private String variant;
    private String ram;
    private Integer ramGb;
    private String storage;
    private Integer storageGb;
    private String color;
    private String networkType;
    private String sku;

    // Display
    private BigDecimal displaySizeInches;
    private String displayResolution;
    private String displayTechnology;
    private Integer refreshRateHz;
    private Integer peakBrightnessNits;

    // Performance
    private String processor;
    private String chipset;
    private String cpuDetails;
    private String gpu;

    // Camera
    private String rearCamera;
    private String frontCamera;
    private String videoRecording;

    // Battery
    private Integer batteryCapacityMah;
    private Integer wiredChargingW;
    private Boolean wirelessCharging;
    private Integer wirelessChargingW;

    // Software & Connectivity
    private String operatingSystem;
    private Boolean fiveGSupport;
    private String wifiSpec;
    private String bluetoothSpec;
    private Boolean nfc;
    private String usbType;

    // Additional Info & Provenance
    private Integer launchYear;
    private LocalDate launchDate;
    private String dimensions;
    private Integer weightGrams;
    private String waterResistance;
    private String productSource;
    private String sourceProductId;
    private String verificationStatus;
}
