package com.comparehub.service.impl;

import com.comparehub.dto.MerchantOfferRequestDto;
import com.comparehub.dto.MerchantOfferResponseDto;
import com.comparehub.dto.ProductCreateRequestDto;
import com.comparehub.dto.ProductResponseDto;
import com.comparehub.exception.BadRequestException;
import com.comparehub.exception.ResourceNotFoundException;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Product;
import com.comparehub.repository.MerchantOfferRepository;
import com.comparehub.repository.ProductRepository;
import com.comparehub.service.OfferVerificationPolicy;
import com.comparehub.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final MerchantOfferRepository merchantOfferRepository;
    private final com.comparehub.service.PriceHistoryService priceHistoryService;
    private final com.comparehub.service.ProductAttributeExtractor attributeExtractor;
    private final com.comparehub.service.ProductAlternativeService alternativeService;
    private final com.comparehub.service.PricePredictionService pricePredictionService;

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "product-comparisons", allEntries = true)
    public ProductResponseDto createProduct(ProductCreateRequestDto request) {
        if (request.getOffers() != null) {
            for (MerchantOfferRequestDto offerDto : request.getOffers()) {
                validateCandidateOffer(offerDto);
            }
        }

        Product product = Product.builder()
                .name(request.getName().trim())
                .brand(request.getBrand() != null ? request.getBrand().trim() : null)
                .category(request.getCategory().trim())
                .imageUrl(request.getImageUrl())
                .offers(new ArrayList<>())
                .build();

        Product savedProduct = productRepository.save(product);

        if (request.getOffers() != null && !request.getOffers().isEmpty()) {
            for (MerchantOfferRequestDto offerDto : request.getOffers()) {
                MerchantOffer offer = MerchantOffer.builder()
                        .product(savedProduct)
                        .merchant(offerDto.getMerchant().trim())
                        .price(offerDto.getPrice())
                        .originalPrice(offerDto.getOriginalPrice())
                        .productUrl(offerDto.getProductUrl().trim())
                        .inStock(offerDto.getInStock() != null ? offerDto.getInStock() : true)
                        .rating(offerDto.getRating())
                        .deliveryText(offerDto.getDeliveryText())
                        .dataSource("MANUAL_ENTRY")
                        .verificationStatus("UNVERIFIED")
                        .isVerified(false)
                        .build();
                MerchantOffer savedOffer = merchantOfferRepository.save(offer);
                savedProduct.getOffers().add(savedOffer);
                priceHistoryService.recordPriceIfChanged(
                        savedProduct, savedOffer.getMerchant(), savedOffer.getPrice(), "INR",
                        "MANUAL_ENTRY", false, "UNVERIFIED");
            }
        }

        return mapToProductResponse(savedProduct);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponseDto getProductById(Long id) {
        Product product = productRepository.findByIdWithSpecsAndOffers(id)
                .or(() -> productRepository.findByIdWithOffers(id))
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        return mapToProductResponse(product);
    }

    @Override
    @Transactional(readOnly = true)
    public com.comparehub.dto.CanonicalProductDetailDto getCanonicalProductDetail(Long id) {
        Product product = productRepository.findByIdWithSpecsAndOffers(id)
                .or(() -> productRepository.findByIdWithOffers(id))
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));

        // 1. Extract generic & structured attributes
        com.comparehub.dto.ProductAttributesDto structuredAttrs =
                attributeExtractor.extractAttributes(product.getName(), product.getBrand(), product.getCategory());

        Map<String, String> specs = new LinkedHashMap<>();
        if (product.getBrand() != null && !product.getBrand().isBlank()) specs.put("Brand", product.getBrand());
        if (product.getCategory() != null && !product.getCategory().isBlank()) specs.put("Category", product.getCategory());
        if (structuredAttrs != null) {
            specs.putAll(structuredAttrs.toMap());
        }
        com.comparehub.dto.SmartphoneSpecDto smartphoneSpecDto = mapSmartphoneSpec(product.getSmartphoneSpec());
        if (smartphoneSpecDto != null) {
            enrichSpecificationsFromSmartphoneSpec(specs, smartphoneSpecDto);
        }
        com.comparehub.dto.LaptopSpecDto laptopSpecDto = mapLaptopSpec(product.getLaptopSpec());

        // 2. Map merchant offers into NormalizedProductOfferDto
        List<MerchantOffer> offersList = product.getOffers();
        if (offersList == null || offersList.isEmpty()) {
            offersList = merchantOfferRepository.findByProductIdOrderByPriceAsc(id);
        }
        List<com.comparehub.dto.NormalizedProductOfferDto> normOffers = new ArrayList<>();
        if (offersList != null) {
            for (MerchantOffer off : offersList) {
                if (!com.comparehub.service.OfferVerificationPolicy.isVerifiedOrStaleOffer(off)) {
                    continue;
                }
                com.comparehub.dto.NormalizedProductOfferDto dto = com.comparehub.dto.NormalizedProductOfferDto.builder()
                        .productId(product.getId())
                        .productName(product.getName())
                        .title(product.getName())
                        .merchant(off.getMerchant())
                        .provider(off.getMerchant())
                        .price(off.getPrice())
                        .currentPrice(off.getPrice())
                        .originalPrice(off.getOriginalPrice())
                        .currency("INR")
                        .productUrl(off.getProductUrl())
                        .inStock(off.getInStock())
                        .availability(off.getInStock())
                        .rating(off.getRating() != null ? off.getRating().doubleValue() : null)
                        .delivery(off.getDeliveryText())
                        .deliveryEstimate(off.getDeliveryText())
                        .imageUrl(product.getImageUrl())
                        .brand(product.getBrand())
                        .category(product.getCategory())
                        .canonicalKey(structuredAttrs != null ? structuredAttrs.getCanonicalKey() : null)
                        .attributes(specs)
                        .dataSource(com.comparehub.service.OfferVerificationPolicy.classifyOffer(off))
                        .lastUpdated(off.getLastVerifiedAt() != null ? off.getLastVerifiedAt() : off.getLastUpdated())
                        .live(com.comparehub.service.OfferVerificationPolicy.isVerifiedLiveOffer(off))
                        .build();
                normOffers.add(dto);
            }
        }

        // Sort cheapest first by default
        normOffers.sort(Comparator.comparing(com.comparehub.dto.NormalizedProductOfferDto::getPrice));

        // Mark cheapest
        if (!normOffers.isEmpty()) {
            normOffers.get(0).setIsCheapest(true);
        }

        BigDecimal bestPrice = !normOffers.isEmpty() ? normOffers.get(0).getPrice() : null;
        String bestMerchant = !normOffers.isEmpty() ? normOffers.get(0).getMerchant() : null;
        BigDecimal highestPrice = !normOffers.isEmpty() ? normOffers.get(normOffers.size() - 1).getPrice() : null;

        // 3. Price History (90D default)
        com.comparehub.dto.ProductPriceHistoryResponseDto priceHistory = null;
        try {
            priceHistory = priceHistoryService.getPriceHistory(id, "90D");
        } catch (Exception e) {
            log.warn("Failed to retrieve price history for product {}: {}", id, e.getMessage());
        }

        // 4. Price Meter Calculation
        com.comparehub.dto.PriceMeterDto priceMeter = null;
        try {
            priceMeter = priceHistoryService.calculatePriceMeter(id, bestPrice, "30D");
        } catch (Exception e) {
            log.warn("Failed to calculate price meter for product {}: {}", id, e.getMessage());
        }

        // 5. ML Price Prediction (Optional, non-blocking)
        com.comparehub.dto.PricePredictionResponseDto mlPred = null;
        try {
            mlPred = pricePredictionService.getPricePrediction(id);
        } catch (Exception e) {
            log.debug("ML price prediction unavailable for product {}: {}", id, e.getMessage());
        }

        // 6. Alternatives discovery
        List<com.comparehub.dto.ProductAlternativeDto> alternatives = new ArrayList<>();
        try {
            com.comparehub.dto.ProductAlternativesResponseDto altResp = alternativeService.getAlternatives(
                    product.getName(), bestPrice, product.getCategory(), product.getBrand(), 4);
            if (altResp != null && altResp.getAlternatives() != null) {
                alternatives = altResp.getAlternatives();
            }
        } catch (Exception e) {
            log.debug("Alternatives discovery error for product {}: {}", id, e.getMessage());
        }

        // Ratings (computed only from verified offers; never fabricated)
        java.util.OptionalDouble avgOpt = normOffers.stream()
                .filter(o -> o.getRating() != null)
                .mapToDouble(com.comparehub.dto.NormalizedProductOfferDto::getRating)
                .average();
        Double avgRating = avgOpt.isPresent() ? Math.round(avgOpt.getAsDouble() * 10.0) / 10.0 : null;

        return com.comparehub.dto.CanonicalProductDetailDto.builder()
                .id(product.getId())
                .canonicalKey(smartphoneSpecDto != null && smartphoneSpecDto.getCanonicalKey() != null ? smartphoneSpecDto.getCanonicalKey() : (laptopSpecDto != null && laptopSpecDto.getCanonicalKey() != null ? laptopSpecDto.getCanonicalKey() : (structuredAttrs != null ? structuredAttrs.getCanonicalKey() : null)))
                .name(product.getName())
                .brand(product.getBrand())
                .category(product.getCategory())
                .imageUrl(product.getImageUrl())
                .rating(avgRating)
                .reviewCount(null)
                .bestCurrentPrice(bestPrice)
                .bestMerchant(bestMerchant)
                .highestCurrentPrice(highestPrice)
                .historicalAveragePrice(priceMeter != null ? priceMeter.getHistoricalAverage() : null)
                .diffPercentFromAverage(priceMeter != null ? priceMeter.getPercentDifferenceFromAverage() : null)
                .structuredAttributes(structuredAttrs)
                .smartphoneSpecs(smartphoneSpecDto)
                .laptopSpecs(laptopSpecDto)
                .specifications(specs)
                .merchantOffers(normOffers)
                .priceMeter(priceMeter)
                .priceHistory(priceHistory)
                .mlPrediction(mlPred)
                .alternatives(alternatives)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductResponseDto> getAllProducts() {
        return productRepository.findAllWithOffers().stream()
                .map(this::mapToProductResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ProductResponseDto> getAllProducts(org.springframework.data.domain.Pageable pageable) {
        return productRepository.findAllWithOffers(pageable)
                .map(this::mapToProductResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductResponseDto> getProductsByCategory(String category) {
        return productRepository.findByCategoryIgnoreCase(category).stream()
                .map(this::mapToProductResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "product-comparisons", allEntries = true)
    public MerchantOfferResponseDto addMerchantOffer(Long productId, MerchantOfferRequestDto offerRequest) {
        validateCandidateOffer(offerRequest);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        MerchantOffer offer = MerchantOffer.builder()
                .product(product)
                .merchant(offerRequest.getMerchant().trim())
                .price(offerRequest.getPrice())
                .originalPrice(offerRequest.getOriginalPrice())
                .productUrl(offerRequest.getProductUrl().trim())
                .inStock(offerRequest.getInStock() != null ? offerRequest.getInStock() : true)
                .rating(offerRequest.getRating())
                .deliveryText(offerRequest.getDeliveryText())
                .dataSource("MANUAL_ENTRY")
                .verificationStatus("UNVERIFIED")
                .isVerified(false)
                .build();

        MerchantOffer savedOffer = merchantOfferRepository.save(offer);
        priceHistoryService.recordPriceIfChanged(
                product, savedOffer.getMerchant(), savedOffer.getPrice(), "INR",
                "MANUAL_ENTRY", false, "UNVERIFIED");
        return mapToOfferResponse(savedOffer);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MerchantOfferResponseDto> getProductOffers(Long productId) {
        if (!productRepository.existsById(productId)) {
            throw new ResourceNotFoundException("Product not found with id: " + productId);
        }
        return filterDisplayOffers(merchantOfferRepository.findByProductIdOrderByPriceAsc(productId)).stream()
                .map(this::mapToOfferResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(value = "product-comparisons", allEntries = true)
    public void deleteProduct(Long id) {
        if (!productRepository.existsById(id)) {
            throw new ResourceNotFoundException("Product not found with id: " + id);
        }
        productRepository.deleteById(id);
    }

    private void validateCandidateOffer(MerchantOfferRequestDto offerDto) {
        if (offerDto == null) {
            throw new BadRequestException("Offer payload is required.");
        }
        if (offerDto.getPrice() == null || offerDto.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Offer price must be a positive INR amount.");
        }
        if (!OfferVerificationPolicy.isValidMerchant(offerDto.getMerchant())) {
            throw new BadRequestException("Merchant name is missing or disallowed.");
        }
        if (!OfferVerificationPolicy.isValidProductUrl(offerDto.getProductUrl())) {
            throw new BadRequestException("Invalid, placeholder, search, or disallowed retailer URL.");
        }
    }

    private List<MerchantOffer> filterDisplayOffers(List<MerchantOffer> rawOffers) {
        if (rawOffers == null || rawOffers.isEmpty()) {
            return List.of();
        }
        List<MerchantOffer> verifiedOrStale = rawOffers.stream()
                .filter(OfferVerificationPolicy::isVerifiedOrStaleOffer)
                .sorted(Comparator.comparing(MerchantOffer::getPrice))
                .collect(Collectors.toList());
        boolean hasLiveOffer = verifiedOrStale.stream()
                .anyMatch(OfferVerificationPolicy::isVerifiedLiveOffer);
        return hasLiveOffer
                ? verifiedOrStale.stream().filter(OfferVerificationPolicy::isVerifiedLiveOffer).collect(Collectors.toList())
                : verifiedOrStale;
    }

    private ProductResponseDto mapToProductResponse(Product product) {
        List<MerchantOfferResponseDto> offerDtos = filterDisplayOffers(product.getOffers()).stream()
                .map(this::mapToOfferResponse)
                .collect(Collectors.toList());

        BigDecimal lowestPrice = offerDtos.stream()
                .map(MerchantOfferResponseDto::getPrice)
                .min(Comparator.naturalOrder())
                .orElse(null);

        return ProductResponseDto.builder()
                .id(product.getId())
                .name(product.getName())
                .brand(product.getBrand())
                .category(product.getCategory())
                .imageUrl(product.getImageUrl())
                .createdAt(product.getCreatedAt())
                .lowestPrice(lowestPrice)
                .verifiedOfferCount(offerDtos.size())
                .catalogueOnly(offerDtos.isEmpty())
                .offers(offerDtos)
                .build();
    }

    private MerchantOfferResponseDto mapToOfferResponse(MerchantOffer offer) {
        String classifiedStatus = OfferVerificationPolicy.classifyOffer(offer);
        return MerchantOfferResponseDto.builder()
                .id(offer.getId())
                .productId(offer.getProduct() != null ? offer.getProduct().getId() : null)
                .merchant(offer.getMerchant())
                .price(offer.getPrice())
                .originalPrice(offer.getOriginalPrice())
                .productUrl(offer.getProductUrl())
                .inStock(offer.getInStock())
                .rating(offer.getRating())
                .deliveryText(offer.getDeliveryText())
                .lastUpdated(offer.getLastVerifiedAt() != null ? offer.getLastVerifiedAt() : offer.getLastUpdated())
                .dataSource(offer.getDataSource())
                .verificationStatus(classifiedStatus)
                .verified("VERIFIED_LIVE".equals(classifiedStatus))
                .build();
    }
    private com.comparehub.dto.SmartphoneSpecDto mapSmartphoneSpec(com.comparehub.model.SmartphoneSpec s) {
        if (s == null) return null;
        return com.comparehub.dto.SmartphoneSpecDto.builder()
                .canonicalKey(s.getCanonicalKey())
                .model(s.getModel())
                .modelNumber(s.getModelNumber())
                .variant(s.getVariant())
                .ram(s.getRam())
                .ramGb(s.getRamGb())
                .storage(s.getStorage())
                .storageGb(s.getStorageGb())
                .color(s.getColor())
                .networkType(s.getNetworkType())
                .sku(s.getSku())
                .displaySizeInches(s.getDisplaySizeInches())
                .displayResolution(s.getDisplayResolution())
                .displayTechnology(s.getDisplayTechnology())
                .refreshRateHz(s.getRefreshRateHz())
                .peakBrightnessNits(s.getPeakBrightnessNits())
                .processor(s.getProcessor())
                .chipset(s.getChipset())
                .cpuDetails(s.getCpuDetails())
                .gpu(s.getGpu())
                .rearCamera(s.getRearCamera())
                .frontCamera(s.getFrontCamera())
                .videoRecording(s.getVideoRecording())
                .batteryCapacityMah(s.getBatteryCapacityMah())
                .wiredChargingW(s.getWiredChargingW())
                .wirelessCharging(s.getWirelessCharging())
                .wirelessChargingW(s.getWirelessChargingW())
                .operatingSystem(s.getOperatingSystem())
                .fiveGSupport(s.getFiveGSupport())
                .wifiSpec(s.getWifiSpec())
                .bluetoothSpec(s.getBluetoothSpec())
                .nfc(s.getNfc())
                .usbType(s.getUsbType())
                .launchYear(s.getLaunchYear())
                .launchDate(s.getLaunchDate())
                .dimensions(s.getDimensions())
                .weightGrams(s.getWeightGrams())
                .waterResistance(s.getWaterResistance())
                .productSource(s.getProductSource())
                .sourceProductId(s.getSourceProductId())
                .verificationStatus(s.getVerificationStatus())
                .build();
    }

    private void enrichSpecificationsFromSmartphoneSpec(Map<String, String> specs, com.comparehub.dto.SmartphoneSpecDto s) {
        if (s.getModel() != null) specs.put("Model", s.getModel());
        if (s.getModelNumber() != null) specs.put("Model Number", s.getModelNumber());
        if (s.getVariant() != null) specs.put("Variant", s.getVariant());
        if (s.getRam() != null) specs.put("RAM", s.getRam());
        if (s.getStorage() != null) specs.put("Storage", s.getStorage());
        if (s.getColor() != null) specs.put("Colour", s.getColor());
        if (s.getNetworkType() != null) specs.put("Network", s.getNetworkType());
        if (s.getDisplaySizeInches() != null) specs.put("Display Size", s.getDisplaySizeInches() + " inches");
        if (s.getDisplayTechnology() != null) specs.put("Display Type", s.getDisplayTechnology());
        if (s.getDisplayResolution() != null) specs.put("Resolution", s.getDisplayResolution());
        if (s.getRefreshRateHz() != null) specs.put("Refresh Rate", s.getRefreshRateHz() + " Hz");
        if (s.getProcessor() != null) specs.put("Processor", s.getProcessor());
        if (s.getChipset() != null) specs.put("Chipset", s.getChipset());
        if (s.getRearCamera() != null) specs.put("Rear Camera", s.getRearCamera());
        if (s.getFrontCamera() != null) specs.put("Front Camera", s.getFrontCamera());
        if (s.getBatteryCapacityMah() != null) specs.put("Battery", s.getBatteryCapacityMah() + " mAh");
        if (s.getWiredChargingW() != null) specs.put("Wired Charging", s.getWiredChargingW() + "W");
        if (s.getOperatingSystem() != null) specs.put("Operating System", s.getOperatingSystem());
        if (s.getLaunchYear() != null) specs.put("Launch Year", String.valueOf(s.getLaunchYear()));
        if (s.getWeightGrams() != null) specs.put("Weight", s.getWeightGrams() + " g");
        if (s.getWaterResistance() != null) specs.put("Water Resistance", s.getWaterResistance());
    }
    private com.comparehub.dto.LaptopSpecDto mapLaptopSpec(com.comparehub.model.LaptopSpec s) {
        if (s == null) return null;
        return com.comparehub.dto.LaptopSpecDto.builder()
                .canonicalKey(s.getCanonicalKey())
                .model(s.getModel())
                .modelNumber(s.getModelNumber())
                .productGeneration(s.getProductGeneration())
                .launchYear(s.getLaunchYear())
                .productType(s.getProductType())
                .processorManufacturer(s.getProcessorManufacturer())
                .processorModel(s.getProcessorModel())
                .processorGeneration(s.getProcessorGeneration())
                .cpuCores(s.getCpuCores())
                .performanceCores(s.getPerformanceCores())
                .efficiencyCores(s.getEfficiencyCores())
                .baseFrequencyGhz(s.getBaseFrequencyGhz())
                .maxFrequencyGhz(s.getMaxFrequencyGhz())
                .gpuManufacturer(s.getGpuManufacturer())
                .gpuModel(s.getGpuModel())
                .gpuType(s.getGpuType())
                .gpuMemoryGb(s.getGpuMemoryGb())
                .ramGb(s.getRamGb())
                .ramType(s.getRamType())
                .ramUpgradeable(s.getRamUpgradeable())
                .maxRamGb(s.getMaxRamGb())
                .storageGb(s.getStorageGb())
                .storageType(s.getStorageType())
                .storageInterface(s.getStorageInterface())
                .screenSizeInches(s.getScreenSizeInches())
                .displayResolution(s.getDisplayResolution())
                .displayTechnology(s.getDisplayTechnology())
                .refreshRateHz(s.getRefreshRateHz())
                .brightnessNits(s.getBrightnessNits())
                .touchscreen(s.getTouchscreen())
                .colorGamut(s.getColorGamut())
                .batteryCapacityWh(s.getBatteryCapacityWh())
                .claimedBatteryLife(s.getClaimedBatteryLife())
                .batteryLifeSource(s.getBatteryLifeSource())
                .weightKg(s.getWeightKg())
                .dimensions(s.getDimensions())
                .chargingPowerW(s.getChargingPowerW())
                .wifiStandard(s.getWifiStandard())
                .bluetoothVersion(s.getBluetoothVersion())
                .usbAPorts(s.getUsbAPorts())
                .usbCPorts(s.getUsbCPorts())
                .thunderboltPorts(s.getThunderboltPorts())
                .hdmiPort(s.getHdmiPort())
                .ethernetPort(s.getEthernetPort())
                .audioJack(s.getAudioJack())
                .sdCardReader(s.getSdCardReader())
                .operatingSystem(s.getOperatingSystem())
                .osVersion(s.getOsVersion())
                .manufacturerWarranty(s.getManufacturerWarranty())
                .productSource(s.getProductSource())
                .sourceProductId(s.getSourceProductId())
                .sourceUrl(s.getSourceUrl())
                .verificationStatus(s.getVerificationStatus())
                .lastVerifiedAt(s.getLastVerifiedAt())
                .build();
    }
}