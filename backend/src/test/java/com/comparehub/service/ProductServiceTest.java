package com.comparehub.service;

import com.comparehub.dto.MerchantOfferRequestDto;
import com.comparehub.dto.MerchantOfferResponseDto;
import com.comparehub.dto.ProductCreateRequestDto;
import com.comparehub.dto.ProductResponseDto;
import com.comparehub.exception.BadRequestException;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Product;
import com.comparehub.repository.MerchantOfferRepository;
import com.comparehub.repository.ProductRepository;
import com.comparehub.service.impl.ProductServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private MerchantOfferRepository merchantOfferRepository;

    @Mock
    private PriceHistoryService priceHistoryService;

    @InjectMocks
    private ProductServiceImpl productService;

    private Product buildProductWithMixedOffers() {
        Product p = Product.builder()
                .id(10L)
                .name("Apple iPhone 15 Pro")
                .brand("Apple")
                .category("Smartphones")
                .createdAt(Instant.now())
                .offers(new ArrayList<>())
                .build();

        MerchantOffer verifiedLive = MerchantOffer.builder()
                .id(101L).product(p).merchant("Amazon").price(new BigDecimal("124900.00"))
                .productUrl("https://www.amazon.in/dp/B0CHX1W1XY")
                .dataSource("AMAZON_CREATORS_API").verificationStatus("VERIFIED_LIVE").isVerified(true)
                .lastVerifiedAt(Instant.now()).inStock(true).build();

        MerchantOffer dummy = MerchantOffer.builder()
                .id(102L).product(p).merchant("OpenCommerce").price(new BigDecimal("50000.00"))
                .productUrl("https://dummyjson.com/products/1")
                .dataSource("DUMMYJSON").verificationStatus("UNVERIFIED").isVerified(false).build();

        MerchantOffer demo = MerchantOffer.builder()
                .id(103L).product(p).merchant("Demo Catalog").price(new BigDecimal("49000.00"))
                .productUrl("https://example.com/iphone")
                .dataSource("DEMO_CATALOG").verificationStatus("DEMO").isVerified(false).build();

        MerchantOffer legacy = MerchantOffer.builder()
                .id(104L).product(p).merchant("Flipkart").price(new BigDecimal("119000.00"))
                .productUrl("https://www.flipkart.com/iphone-15-pro/p/itm123")
                .dataSource("SEEDED_LEGACY").verificationStatus("UNVERIFIED").isVerified(false).build();

        p.getOffers().addAll(List.of(dummy, demo, legacy, verifiedLive));
        return p;
    }

    @Test
    void createProductValidatesOffersAndMarksManualEntriesUnverified() {
        Product savedProduct = Product.builder()
                .id(10L).name("MacBook Pro").brand("Apple").category("Laptops").createdAt(Instant.now()).offers(new ArrayList<>()).build();
        when(productRepository.save(any(Product.class))).thenReturn(savedProduct);
        when(merchantOfferRepository.save(any(MerchantOffer.class))).thenAnswer(inv -> {
            MerchantOffer o = inv.getArgument(0);
            o.setId(201L);
            return o;
        });

        ProductCreateRequestDto request = ProductCreateRequestDto.builder()
                .name("MacBook Pro")
                .brand("Apple")
                .category("Laptops")
                .offers(List.of(MerchantOfferRequestDto.builder()
                        .merchant("Amazon")
                        .price(new BigDecimal("149900.00"))
                        .productUrl("https://www.amazon.in/dp/B0MBP123")
                        .build()))
                .build();

        ProductResponseDto response = productService.createProduct(request);

        assertNotNull(response);
        assertEquals("MacBook Pro", response.getName());
        assertNull(response.getLowestPrice());
        assertEquals(0, response.getVerifiedOfferCount());
        assertTrue(response.getCatalogueOnly());
        assertTrue(response.getOffers().isEmpty());
        verify(priceHistoryService).recordPriceIfChanged(
                eq(savedProduct), eq("Amazon"), eq(new BigDecimal("149900.00")), eq("INR"),
                eq("MANUAL_ENTRY"), eq(false), eq("UNVERIFIED"));
    }

    @Test
    void legacyProductListingsExcludeQuarantinedAndUnverifiedOffersWithoutDeletingThem() {
        Product mixed = buildProductWithMixedOffers();
        Product catalogueOnly = Product.builder()
                .id(20L).name("Pixel 9 Pro").brand("Google").category("Smartphones")
                .createdAt(Instant.now()).offers(new ArrayList<>(List.of(
                        MerchantOffer.builder()
                                .id(201L).merchant("Flipkart").price(new BigDecimal("99999.00"))
                                .productUrl("https://www.flipkart.com/pixel-9-pro/p/xyz")
                                .dataSource("SEEDED_LEGACY").verificationStatus("UNVERIFIED").isVerified(false).build()
                ))).build();

        when(productRepository.findAllWithOffers()).thenReturn(List.of(mixed, catalogueOnly));
        when(productRepository.findAllWithOffers(PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(mixed, catalogueOnly)));
        when(productRepository.findByCategoryIgnoreCase("Smartphones"))
                .thenReturn(List.of(mixed, catalogueOnly));

        List<ProductResponseDto> all = productService.getAllProducts();
        Page<ProductResponseDto> paged = productService.getAllProducts(PageRequest.of(0, 10));
        List<ProductResponseDto> byCategory = productService.getProductsByCategory("Smartphones");

        for (List<ProductResponseDto> list : List.of(all, paged.getContent(), byCategory)) {
            assertThat(list).hasSize(2);
            ProductResponseDto first = list.get(0);
            assertThat(first.getOffers()).hasSize(1);
            assertThat(first.getOffers().get(0).getMerchant()).isEqualTo("Amazon");
            assertThat(first.getOffers().get(0).getVerificationStatus()).isEqualTo("VERIFIED_LIVE");
            assertThat(first.getOffers().get(0).getVerified()).isTrue();
            assertThat(first.getLowestPrice()).isEqualByComparingTo("124900.00");
            assertThat(first.getCatalogueOnly()).isFalse();

            ProductResponseDto second = list.get(1);
            assertThat(second.getOffers()).isEmpty();
            assertThat(second.getLowestPrice()).isNull();
            assertThat(second.getVerifiedOfferCount()).isZero();
            assertThat(second.getCatalogueOnly()).isTrue();
        }
        verify(merchantOfferRepository, never()).delete(any());
        verify(merchantOfferRepository, never()).deleteById(any());
    }

    @Test
    void getProductOffersFiltersOutDemoDummyAndUnverifiedOffers() {
        Product mixed = buildProductWithMixedOffers();
        MerchantOffer staleVerified = MerchantOffer.builder()
                .id(105L).product(mixed).merchant("Amazon").price(new BigDecimal("121000.00"))
                .productUrl("https://www.amazon.in/dp/B0STALE")
                .dataSource("AMAZON_CREATORS_API").verificationStatus("VERIFIED_LIVE").isVerified(true)
                .lastVerifiedAt(Instant.now().minus(72, ChronoUnit.HOURS)).build();

        when(productRepository.existsById(10L)).thenReturn(true);
        when(merchantOfferRepository.findByProductIdOrderByPriceAsc(10L))
                .thenReturn(List.of(mixed.getOffers().get(0), mixed.getOffers().get(1), staleVerified, mixed.getOffers().get(3)));

        List<MerchantOfferResponseDto> offers = productService.getProductOffers(10L);

        assertThat(offers).hasSize(1);
        assertThat(offers.get(0).getId()).isEqualTo(101L);
        assertThat(offers.get(0).getVerificationStatus()).isEqualTo("VERIFIED_LIVE");
        assertThat(offers.get(0).getVerified()).isTrue();
    }

    @Test
    void rejectsInvalidPlaceholderSearchLocalhostAndDisallowedMerchantOffers() {
        List<MerchantOfferRequestDto> badOffers = List.of(
                MerchantOfferRequestDto.builder().merchant("Amazon").price(BigDecimal.ZERO)
                        .productUrl("https://www.amazon.in/dp/B0VALID").build(),
                MerchantOfferRequestDto.builder().merchant("Demo Catalog").price(new BigDecimal("50000"))
                        .productUrl("https://www.amazon.in/dp/B0VALID").build(),
                MerchantOfferRequestDto.builder().merchant("Amazon").price(new BigDecimal("50000"))
                        .productUrl("https://example.com/item").build(),
                MerchantOfferRequestDto.builder().merchant("Amazon").price(new BigDecimal("50000"))
                        .productUrl("https://dummyjson.com/products/1").build(),
                MerchantOfferRequestDto.builder().merchant("Amazon").price(new BigDecimal("50000"))
                        .productUrl("http://localhost:8080/products/1").build(),
                MerchantOfferRequestDto.builder().merchant("Amazon").price(new BigDecimal("50000"))
                        .productUrl("https://www.google.com/search?q=iphone").build(),
                MerchantOfferRequestDto.builder().merchant("Amazon").price(new BigDecimal("50000"))
                        .productUrl("https://www.amazon.in/").build(),
                MerchantOfferRequestDto.builder().merchant("Amazon").price(new BigDecimal("50000"))
                        .productUrl("javascript:alert(1)").build()
        );

        for (MerchantOfferRequestDto bad : badOffers) {
            assertThatThrownBy(() -> productService.addMerchantOffer(10L, bad))
                    .isInstanceOf(BadRequestException.class);
            ProductCreateRequestDto createBad = ProductCreateRequestDto.builder()
                    .name("Test Phone").category("Smartphones").offers(List.of(bad)).build();
            assertThatThrownBy(() -> productService.createProduct(createBad))
                    .isInstanceOf(BadRequestException.class);
        }

        verify(merchantOfferRepository, never()).save(any());
        verify(productRepository, never()).save(any());
    }

    @Test
    void addMerchantOfferPersistsValidManualOfferHonestlyAsUnverified() {
        Product product = Product.builder().id(10L).name("Galaxy S25").category("Smartphones").offers(new ArrayList<>()).build();
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(merchantOfferRepository.save(any(MerchantOffer.class))).thenAnswer(inv -> {
            MerchantOffer o = inv.getArgument(0);
            o.setId(301L);
            return o;
        });

        MerchantOfferResponseDto saved = productService.addMerchantOffer(10L,
                MerchantOfferRequestDto.builder()
                        .merchant("Amazon")
                        .price(new BigDecimal("79999.00"))
                        .productUrl("https://www.amazon.in/dp/B0GALAXYS25")
                        .build());

        assertThat(saved.getVerificationStatus()).isEqualTo("UNVERIFIED");
        assertThat(saved.getVerified()).isFalse();
        assertThat(saved.getDataSource()).isEqualTo("MANUAL_ENTRY");
    }
}
