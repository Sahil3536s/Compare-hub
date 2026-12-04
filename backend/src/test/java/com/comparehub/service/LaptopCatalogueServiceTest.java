package com.comparehub.service;

import com.comparehub.dto.*;
import com.comparehub.model.LaptopSpec;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Product;
import com.comparehub.provider.LaptopCatalogueSource;
import com.comparehub.repository.LaptopSpecRepository;
import com.comparehub.repository.ProductRepository;
import com.comparehub.service.impl.LaptopCatalogueServiceImpl;
import com.comparehub.service.impl.ProductAttributeExtractorImpl;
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
class LaptopCatalogueServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private LaptopSpecRepository laptopSpecRepository;

    @Mock
    private LaptopCatalogueSource mockSource;

    private LaptopCatalogueServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new LaptopCatalogueServiceImpl(
                productRepository,
                laptopSpecRepository,
                new ProductAttributeExtractorImpl(),
                List.of(mockSource)
        );
    }

    private Product buildLaptop(Long id, String name, String brand, String procMfg, String procModel,
                              String gpuType, String gpuModel, Integer ramGb, Integer storageGb,
                              String storageType, BigDecimal screenInches, BigDecimal weightKg,
                              Integer launchYear, String os, BigDecimal price, String merchant) {
        Product p = Product.builder()
                .id(id).name(name).brand(brand).category("Laptops").offers(new ArrayList<>()).build();
        LaptopSpec spec = LaptopSpec.builder()
                .id(id).product(p)
                .canonicalKey((brand + "_" + name + "_" + ramGb + "_" + storageGb).toLowerCase())
                .model(name)
                .processorManufacturer(procMfg)
                .processorModel(procModel)
                .gpuType(gpuType)
                .gpuModel(gpuModel)
                .ramGb(ramGb)
                .storageGb(storageGb)
                .storageType(storageType)
                .screenSizeInches(screenInches)
                .weightKg(weightKg)
                .launchYear(launchYear)
                .operatingSystem(os)
                .build();
        p.setLaptopSpec(spec);
        if (price != null) {
            p.getOffers().add(MerchantOffer.builder()
                    .id(id * 10).product(p).merchant(merchant).price(price)
                    .productUrl("https://www.amazon.in/dp/B0LAPTOP" + id).inStock(true)
                    .dataSource("AUTHORIZED_API").verificationStatus("VERIFIED_LIVE")
                    .isVerified(true).lastVerifiedAt(java.time.Instant.now()).build());
        }
        return p;
    }

    @Test
    void testCatalogueOnlyLaptopHasNullPriceAndSortsLast() {
        Product catalogueOnly = buildLaptop(1L, "ThinkPad X1 Carbon Gen 12", "Lenovo", "Intel", "Core Ultra 7",
                "Integrated", "Intel Arc", 32, 1024, "SSD", new BigDecimal("14.0"), new BigDecimal("1.09"), 2024, "Windows 11", null, null);
        Product priced = buildLaptop(2L, "Apple MacBook Air M3", "Apple", "Apple", "M3",
                "Integrated", "Apple 10-Core GPU", 16, 512, "SSD", new BigDecimal("15.3"), new BigDecimal("1.51"), 2024, "macOS", new BigDecimal("144900"), "Amazon");

        when(productRepository.findAllLaptopsWithSpecsAndOffers()).thenReturn(List.of(catalogueOnly, priced));

        LaptopSearchResponseDto filtered = service.searchLaptops(
                "", null, BigDecimal.ZERO, new BigDecimal("200000"), null, null, null, null, null, null, null, null, null, null, null, null, null, null, "price_asc", 1, 20);
        assertThat(filtered.getItems()).extracting(LaptopProductDto::getId).containsExactly(2L);

        LaptopSearchResponseDto sorted = service.searchLaptops(
                "", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "price_asc", 1, 20);
        assertThat(sorted.getItems()).extracting(LaptopProductDto::getId).containsExactly(2L, 1L);
        assertThat(sorted.getItems().get(1).isCatalogueOnly()).isTrue();
        assertThat(sorted.getItems().get(1).getLowestVerifiedPrice()).isNull();
    }

    @Test
    void testImportRejectsNonLaptopsAndReportsAccurateMetrics() {
        when(laptopSpecRepository.findByProductSourceAndSourceProductId("WIKIDATA", "Q1")).thenReturn(Optional.empty());
        when(laptopSpecRepository.findByCanonicalKey(any())).thenReturn(Optional.empty());
        when(productRepository.findFirstByNameIgnoreCase(any())).thenReturn(Optional.empty());
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            if (p.getId() == null) p.setId(100L);
            return p;
        });
        when(laptopSpecRepository.save(any(LaptopSpec.class))).thenAnswer(inv -> inv.getArgument(0));

        List<LaptopCatalogueEntryDto> entries = List.of(
                LaptopCatalogueEntryDto.builder().name("Dell XPS 13").brand("Dell").productSource("WIKIDATA").sourceProductId("Q1").build(),
                LaptopCatalogueEntryDto.builder().name("Apple iPad Pro").brand("Apple").productSource("WIKIDATA").sourceProductId("Q2").build(),
                LaptopCatalogueEntryDto.builder().name("Dell 27 UltraSharp Monitor").brand("Dell").productSource("WIKIDATA").sourceProductId("Q3").build(),
                LaptopCatalogueEntryDto.builder().name("Logitech Wireless Mouse").brand("Logitech").productSource("WIKIDATA").sourceProductId("Q4").build(),
                LaptopCatalogueEntryDto.builder().name("Q99999").productSource("WIKIDATA").sourceProductId("Q99999").build()
        );

        Map<String, Object> result = service.importCatalogue(entries);
        assertThat(result.get("fetchedCount")).isEqualTo(5);
        assertThat(result.get("insertedCount")).isEqualTo(1);
        assertThat(result.get("rejectedCount")).isEqualTo(4);
        assertThat(result.get("failedCount")).isEqualTo(0);
    }

    @Test
    void testVariantSeparationForProcessorRamStorageAndScreenSize() {
        when(laptopSpecRepository.findByProductSourceAndSourceProductId(any(), any())).thenReturn(Optional.empty());
        when(laptopSpecRepository.findByCanonicalKey(any())).thenReturn(Optional.empty());
        when(productRepository.findFirstByNameIgnoreCase(any())).thenReturn(Optional.empty());
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            if (p.getId() == null) p.setId(101L);
            return p;
        });
        when(laptopSpecRepository.save(any(LaptopSpec.class))).thenAnswer(inv -> inv.getArgument(0));

        LaptopProductDto v1 = service.upsertLaptop(LaptopCatalogueEntryDto.builder()
                .name("MacBook Pro 14 (M3, 16GB, 512GB)").brand("Apple").model("MacBook Pro")
                .processorModel("M3").ramGb(16).storageGb(512).screenSizeInches(new BigDecimal("14.2"))
                .productSource("WIKIDATA").sourceProductId("Q10").build());
        LaptopProductDto v2 = service.upsertLaptop(LaptopCatalogueEntryDto.builder()
                .name("MacBook Pro 16 (M3 Pro, 32GB, 1TB)").brand("Apple").model("MacBook Pro")
                .processorModel("M3 Pro").ramGb(32).storageGb(1024).screenSizeInches(new BigDecimal("16.2"))
                .productSource("WIKIDATA").sourceProductId("Q11").build());

        assertThat(v1.getSpecs().getCanonicalKey()).isNotEqualTo(v2.getSpecs().getCanonicalKey());
    }

    @Test
    void testDuplicateSyncReportsSkippedDuplicateCount() {
        Product existing = buildLaptop(5L, "ThinkPad X1", "Lenovo", "Intel", "Core i7",
                "Integrated", null, 16, 512, "SSD", new BigDecimal("14.0"), new BigDecimal("1.12"), 2023, "Windows 11", null, null);
        existing.getLaptopSpec().setProductSource("WIKIDATA");
        existing.getLaptopSpec().setSourceProductId("Q555");
        existing.getLaptopSpec().setVerificationStatus("SOURCE_ATTRIBUTED");
        existing.getLaptopSpec().setModel("ThinkPad X1");

        when(mockSource.isConfigured()).thenReturn(true);
        when(mockSource.getSourceName()).thenReturn("WIKIDATA");
        when(mockSource.fetchLaptops("ThinkPad", 5, 0)).thenReturn(List.of(
                LaptopCatalogueEntryDto.builder()
                        .name("ThinkPad X1").brand("Lenovo").model("ThinkPad X1")
                        .processorManufacturer("Intel").processorModel("Core i7")
                        .ramGb(16).storageGb(512).storageType("SSD")
                        .operatingSystem("Windows 11").launchYear(2023)
                        .productSource("WIKIDATA").sourceProductId("Q555")
                        .verificationStatus("SOURCE_ATTRIBUTED").build()
        ));
        when(laptopSpecRepository.findByProductSourceAndSourceProductId("WIKIDATA", "Q555"))
                .thenReturn(Optional.of(existing.getLaptopSpec()));

        Map<String, Object> summary = service.syncFromExternalSources("ThinkPad", 5);
        assertThat(summary.get("fetchedCount")).isEqualTo(1);
        assertThat(summary.get("insertedCount")).isEqualTo(0);
        assertThat(summary.get("updatedCount")).isEqualTo(0);
        assertThat(summary.get("skippedDuplicateCount")).isEqualTo(1);
        verify(productRepository, never()).save(any());
    }

    @Test
    void testCompareLaptopsMarksMissingSpecsNotAvailable() {
        Product l1 = buildLaptop(1L, "Dell XPS 13", "Dell", "Intel", "Core i7", null, null,
                16, 512, "SSD", new BigDecimal("13.4"), null, 2024, "Windows 11", new BigDecimal("119990"), "Amazon");
        Product l2 = buildLaptop(2L, "MacBook Air M3", "Apple", "Apple", "M3", "Integrated", "Apple GPU",
                16, 512, "SSD", new BigDecimal("13.6"), new BigDecimal("1.24"), 2024, "macOS", new BigDecimal("114900"), "Flipkart");

        when(productRepository.findAllByIdInWithLaptopSpecsAndOffers(List.of(1L, 2L))).thenReturn(List.of(l1, l2));

        LaptopComparisonDto cmp = service.compareLaptops(List.of(1L, 2L));
        assertThat(cmp.getLaptops()).hasSize(2);
        assertThat(cmp.isHasDifferences()).isTrue();
        LaptopComparisonDto.ComparisonRow weightRow = cmp.getRows().stream()
                .filter(r -> "weight".equals(r.getKey())).findFirst().orElseThrow();
        assertThat(weightRow.getValues().get(1L)).isEqualTo("Not available");
        assertThat(weightRow.getValues().get(2L)).isEqualTo("1.24 kg");
    }

    @Test
    void testRecommendLaptopsWithDedicatedGpuAndBudget() {
        Product integrated = buildLaptop(1L, "Ultrabook Basic", "HP", "Intel", "Core i5", "Integrated", "Intel UHD",
                8, 512, "SSD", new BigDecimal("14.0"), new BigDecimal("1.40"), 2024, "Windows 11", new BigDecimal("55000"), "Amazon");
        Product dedicated = buildLaptop(2L, "Asus ROG Zephyrus", "Asus", "AMD", "Ryzen 9", "Dedicated", "NVIDIA RTX 4060",
                16, 1024, "SSD", new BigDecimal("16.0"), new BigDecimal("1.85"), 2024, "Windows 11", new BigDecimal("139990"), "Flipkart");

        when(productRepository.findAllLaptopsWithSpecsAndOffers()).thenReturn(List.of(integrated, dedicated));

        List<LaptopProductDto> recs = service.recommendLaptops(
                new BigDecimal("150000"), null, null, 16, 512, true, null, null, 5);
        assertThat(recs).hasSize(1);
        assertThat(recs.get(0).getId()).isEqualTo(2L);
        assertThat(recs.get(0).getRecommendationReasons()).anyMatch(r -> r.contains("Dedicated GPU"));
    }
}
