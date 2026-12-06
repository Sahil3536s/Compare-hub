package com.comparehub.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LaptopCatalogueEntryDto {

    @NotBlank(message = "Laptop name is required")
    private String name;

    private String brand;
    private String imageUrl;

    // Identity
    private String model;
    private String modelNumber;
    private String productGeneration;
    private Integer launchYear;
    private String productType;

    // Processor
    private String processorManufacturer;
    private String processorModel;
    private String processorGeneration;
    private Integer cpuCores;
    private Integer performanceCores;
    private Integer efficiencyCores;
    private BigDecimal baseFrequencyGhz;
    private BigDecimal maxFrequencyGhz;

    // Graphics
    private String gpuManufacturer;
    private String gpuModel;
    private String gpuType;
    private Integer gpuMemoryGb;

    // Memory & Storage
    private Integer ramGb;
    private String ramType;
    private Boolean ramUpgradeable;
    private Integer maxRamGb;
    private Integer storageGb;
    private String storageType;
    private String storageInterface;

    // Display
    private BigDecimal screenSizeInches;
    private String displayResolution;
    private String displayTechnology;
    private Integer refreshRateHz;
    private Integer brightnessNits;
    private Boolean touchscreen;
    private String colorGamut;

    // Battery & Physical
    private BigDecimal batteryCapacityWh;
    private String claimedBatteryLife;
    private String batteryLifeSource;
    private BigDecimal weightKg;
    private String dimensions;
    private Integer chargingPowerW;

    // Connectivity & Ports
    private String wifiStandard;
    private String bluetoothVersion;
    private Integer usbAPorts;
    private Integer usbCPorts;
    private Integer thunderboltPorts;
    private String hdmiPort;
    private Boolean ethernetPort;
    private Boolean audioJack;
    private Boolean sdCardReader;

    // Software & Warranty
    private String operatingSystem;
    private String osVersion;
    private String manufacturerWarranty;

    // Provenance
    private String productSource;
    private String sourceProductId;
    private String sourceUrl;
    private String verificationStatus;
    private Instant lastVerifiedAt;
}
