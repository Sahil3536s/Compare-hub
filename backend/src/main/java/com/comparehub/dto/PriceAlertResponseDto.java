package com.comparehub.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PriceAlertResponseDto {
    private Long id;
    private Long userId;
    private String userName;
    private String userEmail;
    private Boolean emailVerified;
    private Boolean emailAlertsConsent;
    private Boolean pushAlertsConsent;
    private Long productId;
    private String productName;
    private String preferredMerchant;
    private BigDecimal targetPrice;
    private Boolean active;
    private String alertStatus;
    private Instant lastCheckedAt;
    private BigDecimal lastCheckedPrice;
    private Instant triggeredAt;
    private BigDecimal triggeredPrice;
    private String triggeredMerchant;
    private String triggeredProductUrl;
    private BigDecimal lastNotifiedPrice;
    private Instant lastNotifiedAt;
    private String notificationStatus;
    private String notificationError;
    @Builder.Default
    private List<PriceAlertEventDto> history = new ArrayList<>();
    private Instant createdAt;
}
