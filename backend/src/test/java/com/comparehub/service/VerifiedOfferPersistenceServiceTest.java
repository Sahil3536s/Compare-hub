package com.comparehub.service;

import com.comparehub.dto.NormalizedProductOfferDto;
import com.comparehub.model.MerchantOffer;
import com.comparehub.model.Product;
import com.comparehub.model.ProductPriceHistory;
import com.comparehub.model.SmartphoneSpec;
import com.comparehub.repository.MerchantOfferRepository;
import com.comparehub.repository.ProductPriceHistoryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VerifiedOfferPersistenceServiceTest {

    @Mock
    private MerchantOfferRepository merchantOfferRepository;

    @Mock
    private ProductPriceHistoryRepository priceHistoryRepository;

    @Spy
    private RetailerProductMatcher productMatcher = new RetailerProductMatcher();

    @InjectMocks
    private VerifiedOfferPersistenceService service;

    @Test
    void persistsVerifiedInrOfferAndRecordsVerifiedPriceHistory() {
        Product product = Product.builder().id(10L).name("Apple iPhone 15 Pro").brand("Apple").category("Smartphones").build();
        SmartphoneSpec spec = SmartphoneSpec.builder().model("iPhone 15 Pro").storage("128GB").build();

        NormalizedProductOfferDto validOffer = NormalizedProductOfferDto.builder()
                .title("Apple iPhone 15 Pro (128GB) - Natural Titanium")
                .merchant("Amazon")
                .brand("Apple")
                .storage("128GB")
                .price(new BigDecimal("127990.00"))
                .currency("INR")
                .productUrl("https://www.amazon.in/dp/B0CHX1W1XY")
                .dataSource("AMAZON_CREATORS_API")
                .live(true)
                .lastUpdated(Instant.now())
                .build();

        when(merchantOfferRepository.findByProductIdAndMerchantIgnoreCase(10L, "Amazon")).thenReturn(Optional.empty());
        when(priceHistoryRepository.findTopByProductIdAndMerchantOrderByRecordedAtDesc(10L, "Amazon")).thenReturn(Optional.empty());
        when(merchantOfferRepository.save(any(MerchantOffer.class))).thenAnswer(inv -> inv.getArgument(0));

        VerifiedOfferPersistenceService.PersistenceSummary summary =
                service.persistVerifiedOffers(product, spec, null, List.of(validOffer));

        assertThat(summary.verifiedSaved()).isEqualTo(1);
        assertThat(summary.rejected()).isEqualTo(0);
        assertThat(summary.historyRecorded()).isEqualTo(1);

        ArgumentCaptor<MerchantOffer> offerCaptor = ArgumentCaptor.forClass(MerchantOffer.class);
        verify(merchantOfferRepository).save(offerCaptor.capture());
        assertThat(offerCaptor.getValue().getIsVerified()).isTrue();
        assertThat(offerCaptor.getValue().getVerificationStatus()).isEqualTo("VERIFIED_LIVE");

        ArgumentCaptor<ProductPriceHistory> historyCaptor = ArgumentCaptor.forClass(ProductPriceHistory.class);
        verify(priceHistoryRepository).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getDataSource()).isEqualTo("VERIFIED_LIVE");
        assertThat(historyCaptor.getValue().getIsLive()).isTrue();
        assertThat(historyCaptor.getValue().getCurrency()).isEqualTo("INR");
    }

    @Test
    void rejectsDemoNonInrAndMismatchedVariantWithoutCreatingHistory() {
        Product product = Product.builder().id(11L).name("Apple iPhone 15 Pro").brand("Apple").category("Smartphones").build();
        SmartphoneSpec spec = SmartphoneSpec.builder().model("iPhone 15 Pro").storage("128GB").build();

        NormalizedProductOfferDto demoOffer = NormalizedProductOfferDto.builder()
                .title("Apple iPhone 15 Pro (128GB)")
                .merchant("Demo Catalog")
                .brand("Apple")
                .price(new BigDecimal("120000"))
                .currency("INR")
                .productUrl("https://www.amazon.in/dp/B0TEST")
                .dataSource("DEMO_CATALOG")
                .live(true)
                .build();

        NormalizedProductOfferDto usdOffer = NormalizedProductOfferDto.builder()
                .title("Apple iPhone 15 Pro (128GB)")
                .merchant("Amazon")
                .brand("Apple")
                .price(new BigDecimal("999"))
                .currency("USD")
                .productUrl("https://www.amazon.in/dp/B0TEST")
                .dataSource("AMAZON_CREATORS_API")
                .live(true)
                .build();

        NormalizedProductOfferDto wrongVariant = NormalizedProductOfferDto.builder()
                .title("Apple iPhone 15 Pro (256GB)")
                .merchant("Amazon")
                .brand("Apple")
                .storage("256GB")
                .price(new BigDecimal("137990"))
                .currency("INR")
                .productUrl("https://www.amazon.in/dp/B0TEST")
                .dataSource("AMAZON_CREATORS_API")
                .live(true)
                .build();

        VerifiedOfferPersistenceService.PersistenceSummary summary =
                service.persistVerifiedOffers(product, spec, null, List.of(demoOffer, usdOffer, wrongVariant));

        assertThat(summary.verifiedSaved()).isEqualTo(0);
        assertThat(summary.rejected()).isEqualTo(3);
        assertThat(summary.historyRecorded()).isEqualTo(0);
        verify(merchantOfferRepository, never()).save(any());
        verify(priceHistoryRepository, never()).save(any());
    }
}
