package com.comparehub.dto;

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
public class PriceAlertEventDto {
    private Long id;
    private String eventType;
    private BigDecimal observedPrice;
    private String merchant;
    private String productUrl;
    private String channel;
    private String deliveryStatus;
    private String message;
    private Instant createdAt;
}
