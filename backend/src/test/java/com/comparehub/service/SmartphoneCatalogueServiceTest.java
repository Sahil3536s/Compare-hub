package com.comparehub.service;

import com.comparehub.dto.*;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Product;
import com.comparehub.model.SmartphoneSpec;
import com.comparehub.provider.SmartphoneCatalogueSource;
import com.comparehub.repository.ProductRepository;
import com.comparehub.repository.SmartphoneSpecRepository;
import com.comparehub.service.impl.ProductAttributeExtractorImpl;
import com.comparehub.service.impl.SmartphoneCatalogueServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SmartphoneCatalogueServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private SmartphoneSpecRepository smartphoneSpecRepository;

    @Mock
    private SmartphoneCatalogueSource mockSource;

    private ProductAttributeExtractor attributeExtractor;
    private SmartphoneCatalogueServiceImpl service;

    @BeforeEach
    void setUp() {
        attributeExtractor = new ProductAttributeExtractorImpl();
        service = new SmartphoneCatalogueServiceImpl(
                productRepository,
                smartphoneSpecRepository,
                attributeExtractor,
                List.of(mockSource)
        );
    }

    private Product buildPhone(Long id, String name, String brand, String model, String variant,
                               String ram, Integer ramGb, String storage, Integer storageGb,
                               Integer batteryMah, BigDecimal displayInches, Integer launchYear,
                               String os, Boolean fiveG, BigDecimal offerPrice, String merchant) {
        Product p = Product.builder()
                .id(id)
                .name(name)
                .brand(brand)
                .category("Smartphones")
                .offers(new ArrayList<>())
                .build();

        SmartphoneSpec spec = SmartphoneSpec.builder()
                .id(id)
                .product(p)
                .canonicalKey((brand + "_" + model + "_" + (variant != null ? variant : "") + "_" + ram + "_" + storage).toLowerCase())
                .model(model)
                .variant(variant)
                .ram(ram)
                .ramGb(ramGb)
                .storage(storage)
                .storageGb(storageGb)
                .batteryCapacityMah(batteryMah)
                .displaySizeInches(displayInches)
                .launchYear(launchYear)
                .operatingSystem(os)
                .fiveGSupport(fiveG)
                .networkType(Boolean.TRUE.equals(fiveG) ? "5G" : "4G")
                .build();
        p.setSmartphoneSpec(spec);

        if (offerPrice != null) {
            p.getOffers().add(MerchantOffer.builder()
                    .id(id * 10)
                    .product(p)
                    .merchant(merchant)
                    .price(offerPrice)
                    .productUrl("https://www.amazon.in/dp/B0TEST" + id)
                    .inStock(true)
                    .dataSource("AUTHORIZED_API")
                    .verificationStatus("VERIFIED_LIVE")
                    .isVerified(true)
                    .lastVerifiedAt(java.time.Instant.now())
                    .build());
        }
        return p;
    }

    @Test
    void testCatalogueOnlySmartphoneHasNullPriceAndNoFakeOffers() {
        Product catalogueOnly = buildPhone(1L, "Nothing Phone (3) (12GB, 256GB)", "Nothing",
                "Phone (3)", null, "12GB", 12, "256GB", 256, 5000, new BigDecimal("6.70"), 2025, "Android 15", true, null, null);
        when(productRepository.findAllSmartphonesWithSpecsAndOffers()).thenReturn(List.of(catalogueOnly));

        SmartphoneSearchResponseDto res = service.searchSmartphones(
                "", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "relevance", 1, 20);

        assertThat(res.getItems()).hasSize(1);
        SmartphoneProductDto dto = res.getItems().get(0);
        assertThat(dto.isCatalogueOnly()).isTrue();
        assertThat(dto.getLowestVerifiedPrice()).isNull();
        assertThat(dto.getVerifiedOfferCount()).isZero();
    }

    @Test
    void testPriceFilterAndSortDoNotTreatCatalogueOnlyAsZero() {
        Product catalogueOnly = buildPhone(1L, "Google Pixel 9 Pro (16GB, 256GB)", "Google",
                "Pixel 9 Pro", "Pro", "16GB", 16, "256GB", 256, 4700, new BigDecimal("6.30"), 2024, "Android 14", true, null, null);
        Product pricedPhone = buildPhone(2L, "OnePlus 13 (12GB, 256GB)", "OnePlus",
                "OnePlus 13", null, "12GB", 12, "256GB", 256, 6000, new BigDecimal("6.82"), 2025, "OxygenOS 15", true, new BigDecimal("69999"), "Amazon");

        when(productRepository.findAllSmartphonesWithSpecsAndOffers()).thenReturn(List.of(catalogueOnly, pricedPhone));

        // Price filter should exclude catalogue-only phone (never treat as ₹0)
        SmartphoneSearchResponseDto filtered = service.searchSmartphones(
                "", null, BigDecimal.ZERO, new BigDecimal("80000"), null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "price_asc", 1, 20);
        assertThat(filtered.getItems()).extracting(SmartphoneProductDto::getId).containsExactly(2L);

        // Sort price_asc should put priced phone first and catalogue-only phone last
        SmartphoneSearchResponseDto sorted = service.searchSmartphones(
                "", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "price_asc", 1, 20);
        assertThat(sorted.getItems()).extracting(SmartphoneProductDto::getId).containsExactly(2L, 1L);
    }

    @Test
    void testSearchHandlesNaturalKeywordsAliasesAndVariants() {
        Product iphone16 = buildPhone(1L, "Apple iPhone 16 (8GB, 128GB)", "Apple",
                "iPhone 16", null, "8GB", 8, "128GB", 128, 3561, new BigDecimal("6.10"), 2024, "iOS 18", true, new BigDecimal("79900"), "Amazon");
        Product iphone16Pro = buildPhone(2L, "Apple iPhone 16 Pro (8GB, 256GB)", "Apple",
                "iPhone 16 Pro", "Pro", "8GB", 8, "256GB", 256, 3582, new BigDecimal("6.30"), 2024, "iOS 18", true, new BigDecimal("119900"), "Flipkart");
        Product s25Ultra = buildPhone(3L, "Samsung Galaxy S25 Ultra (12GB, 256GB)", "Samsung",
                "Galaxy S25 Ultra", "Ultra", "12GB", 12, "256GB", 256, 5000, new BigDecimal("6.90"), 2025, "Android 15", true, new BigDecimal("129999"), "Croma");

        when(productRepository.findAllSmartphonesWithSpecsAndOffers()).thenReturn(List.of(iphone16, iphone16Pro, s25Ultra));

        SmartphoneSearchResponseDto res = service.searchSmartphones(
                "iphone 16 128 gb", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "relevance", 1, 20);
        assertThat(res.getItems()).extracting(SmartphoneProductDto::getId).containsExactly(1L);

        SmartphoneSearchResponseDto s25Res = service.searchSmartphones(
                "samsung galaxy s25 ultra", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "relevance", 1, 20);
        assertThat(s25Res.getItems()).extracting(SmartphoneProductDto::getId).containsExactly(3L);
    }

    @Test
    void testDynamicFacetsOnlyIncludeBrandsPresentInCatalogue() {
        Product onePlus = buildPhone(1L, "OnePlus 13 (12GB, 256GB)", "OnePlus",
                "OnePlus 13", null, "12GB", 12, "256GB", 256, 6000, new BigDecimal("6.82"), 2025, "Android 15", true, null, null);
        when(productRepository.findAllSmartphonesWithSpecsAndOffers()).thenReturn(List.of(onePlus));

        SmartphoneSearchResponseDto res = service.searchSmartphones(
                "", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "relevance", 1, 20);

        assertThat(res.getFacets().getBrands()).extracting(SmartphoneFacetsDto.FacetValueCount::getValue)
                .containsExactly("OnePlus");
    }

    @Test
    void testUpsertPreventsDuplicateAndPreservesDistinctVariants() {
        when(smartphoneSpecRepository.findByProductSourceAndSourceProductId(any(), any())).thenReturn(Optional.empty());
        when(smartphoneSpecRepository.findByCanonicalKey(any())).thenReturn(Optional.empty());
        when(productRepository.findFirstByNameIgnoreCase(any())).thenReturn(Optional.empty());
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            if (p.getId() == null) p.setId(100L);
            return p;
        });
        when(smartphoneSpecRepository.save(any(SmartphoneSpec.class))).thenAnswer(inv -> inv.getArgument(0));

        SmartphoneCatalogueEntryDto entry128 = SmartphoneCatalogueEntryDto.builder()
                .name("Apple iPhone 16 (128GB)")
                .brand("Apple")
                .model("iPhone 16")
                .storage("128GB")
                .productSource("WIKIDATA")
                .sourceProductId("Q1")
                .build();

        SmartphoneCatalogueEntryDto entry256 = SmartphoneCatalogueEntryDto.builder()
                .name("Apple iPhone 16 (256GB)")
                .brand("Apple")
                .model("iPhone 16")
                .storage("256GB")
                .productSource("WIKIDATA")
                .sourceProductId("Q2")
                .build();

        SmartphoneProductDto p1 = service.upsertSmartphone(entry128);
        SmartphoneProductDto p2 = service.upsertSmartphone(entry256);

        assertThat(p1.getSpecs().getCanonicalKey()).isNotEqualTo(p2.getSpecs().getCanonicalKey());
    }

    @Test
    void testCompareSmartphonesMarksMissingSpecsAsNotAvailable() {
        Product p1 = buildPhone(1L, "Apple iPhone 16 (8GB, 128GB)", "Apple",
                "iPhone 16", null, "8GB", 8, "128GB", 128, null, new BigDecimal("6.10"), 2024, "iOS 18", true, new BigDecimal("79900"), "Amazon");
        Product p2 = buildPhone(2L, "OnePlus 13 (12GB, 256GB)", "OnePlus",
                "OnePlus 13", null, "12GB", 12, "256GB", 256, 6000, new BigDecimal("6.82"), 2025, "OxygenOS 15", true, new BigDecimal("69999"), "Amazon");

        when(productRepository.findAllByIdInWithSpecsAndOffers(List.of(1L, 2L))).thenReturn(List.of(p1, p2));

        SmartphoneComparisonDto cmp = service.compareSmartphones(List.of(1L, 2L));
        assertThat(cmp.getSmartphones()).hasSize(2);
        assertThat(cmp.isHasDifferences()).isTrue();

        SmartphoneComparisonDto.ComparisonRow batteryRow = cmp.getRows().stream()
                .filter(r -> "battery".equals(r.getKey()))
                .findFirst()
                .orElseThrow();
        assertThat(batteryRow.getValues().get(1L)).isEqualTo("Not available");
        assertThat(batteryRow.getValues().get(2L)).isEqualTo("6000 mAh");
    }

    @Test
    void testRecommendSmartphonesExplainsReasonsAndRespectsBudget() {
        Product expensive = buildPhone(1L, "Apple iPhone 16 Pro Max (8GB, 256GB)", "Apple",
                "iPhone 16 Pro Max", "Pro Max", "8GB", 8, "256GB", 256, 4685, new BigDecimal("6.90"), 2024, "iOS 18", true, new BigDecimal("144900"), "Amazon");
        Product withinBudget = buildPhone(2L, "OnePlus 13R (12GB, 256GB)", "OnePlus",
                "OnePlus 13R", null, "12GB", 12, "256GB", 256, 6000, new BigDecimal("6.78"), 2025, "OxygenOS 15", true, new BigDecimal("42999"), "Amazon");

        when(productRepository.findAllSmartphonesWithSpecsAndOffers()).thenReturn(List.of(expensive, withinBudget));

        List<SmartphoneProductDto> recs = service.recommendSmartphones(
                new BigDecimal("50000"), null, 8, 128, null, 5000, false, false, true, 5);

        assertThat(recs).hasSize(1);
        assertThat(recs.get(0).getId()).isEqualTo(2L);
        assertThat(recs.get(0).getRecommendationReasons()).isNotEmpty();
    }

    @Test
    void testImportCatalogueReportsAccurateMetricsAndRejectsNonSmartphones() {
        when(smartphoneSpecRepository.findByProductSourceAndSourceProductId("WIKIDATA", "Q10")).thenReturn(Optional.empty());
        when(smartphoneSpecRepository.findByCanonicalKey(any())).thenReturn(Optional.empty());
        when(productRepository.findFirstByNameIgnoreCase(any())).thenReturn(Optional.empty());
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            if (p.getId() == null) p.setId(200L);
            return p;
        });
        when(smartphoneSpecRepository.save(any(SmartphoneSpec.class))).thenAnswer(inv -> inv.getArgument(0));

        SmartphoneCatalogueEntryDto validPhone = SmartphoneCatalogueEntryDto.builder()
                .name("Google Pixel 9")
                .brand("Google")
                .productSource("WIKIDATA")
                .sourceProductId("Q10")
                .build();
        SmartphoneCatalogueEntryDto tablet = SmartphoneCatalogueEntryDto.builder()
                .name("Apple iPad Pro")
                .brand("Apple")
                .productSource("WIKIDATA")
                .sourceProductId("Q11")
                .build();
        SmartphoneCatalogueEntryDto unresolved = SmartphoneCatalogueEntryDto.builder()
                .name("Q999999")
                .productSource("WIKIDATA")
                .sourceProductId("Q999999")
                .build();

        Map<String, Object> result = service.importCatalogue(List.of(validPhone, tablet, unresolved));
        assertThat(result.get("fetchedCount")).isEqualTo(3);
        assertThat(result.get("insertedCount")).isEqualTo(1);
        assertThat(result.get("updatedCount")).isEqualTo(0);
        assertThat(result.get("skippedDuplicateCount")).isEqualTo(0);
        assertThat(result.get("rejectedCount")).isEqualTo(2);
        assertThat(result.get("failedCount")).isEqualTo(0);
    }

    @Test
    void testDuplicateSyncReportsSkippedDuplicateCountWithoutInserting() {
        Product existing = buildPhone(50L, "Pixel 8", "Google", "Pixel 8", null, null, null, null, null, null, null, 2023, "Android 14", true, null, null);
        existing.getSmartphoneSpec().setProductSource("WIKIDATA");
        existing.getSmartphoneSpec().setSourceProductId("Q888");
        existing.getSmartphoneSpec().setVerificationStatus("SOURCE_ATTRIBUTED");
        existing.getSmartphoneSpec().setModel("Pixel 8");

        when(mockSource.isConfigured()).thenReturn(true);
        when(mockSource.getSourceName()).thenReturn("WIKIDATA");
        when(mockSource.fetchSmartphones("Pixel", 5, 0)).thenReturn(List.of(
                SmartphoneCatalogueEntryDto.builder()
                        .name("Pixel 8")
                        .brand("Google")
                        .model("Pixel 8")
                        .operatingSystem("Android 14")
                        .launchYear(2023)
                        .productSource("WIKIDATA")
                        .sourceProductId("Q888")
                        .verificationStatus("SOURCE_ATTRIBUTED")
                        .build()
        ));
        when(smartphoneSpecRepository.findByProductSourceAndSourceProductId("WIKIDATA", "Q888"))
                .thenReturn(Optional.of(existing.getSmartphoneSpec()));

        Map<String, Object> summary = service.syncFromExternalSources("Pixel", 5);
        assertThat(summary.get("fetchedCount")).isEqualTo(1);
        assertThat(summary.get("insertedCount")).isEqualTo(0);
        assertThat(summary.get("updatedCount")).isEqualTo(0);
        assertThat(summary.get("skippedDuplicateCount")).isEqualTo(1);
        assertThat(summary.get("rejectedCount")).isEqualTo(0);
        verify(productRepository, never()).save(any());
    }
}
