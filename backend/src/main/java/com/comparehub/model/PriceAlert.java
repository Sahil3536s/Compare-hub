package com.comparehub.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "price_alerts", indexes = {
    @Index(name = "idx_price_alerts_user_id", columnList = "user_id"),
    @Index(name = "idx_price_alerts_product_id", columnList = "product_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull(message = "User is required")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @NotNull(message = "Product is required")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @NotNull(message = "Target price is required")
    @DecimalMin(value = "0.01", message = "Target price must be greater than zero")
    @Column(name = "target_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal targetPrice;

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    @Column(name = "alert_status", nullable = false, length = 30)
    @Builder.Default
    private String alertStatus = "ACTIVE";

    @Column(name = "preferred_merchant", length = 100)
    private String preferredMerchant;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "last_checked_price", precision = 12, scale = 2)
    private BigDecimal lastCheckedPrice;

    @Column(name = "triggered_at")
    private Instant triggeredAt;

    @Column(name = "triggered_price", precision = 12, scale = 2)
    private BigDecimal triggeredPrice;

    @Column(name = "triggered_merchant", length = 100)
    private String triggeredMerchant;

    @Column(name = "triggered_product_url", length = 2000)
    private String triggeredProductUrl;

    @Column(name = "last_notified_price", precision = 12, scale = 2)
    private BigDecimal lastNotifiedPrice;

    @Column(name = "last_notified_at")
    private Instant lastNotifiedAt;

    @Column(name = "notification_status", nullable = false, length = 40)
    @Builder.Default
    private String notificationStatus = "PENDING";

    @Column(name = "notification_error", length = 500)
    private String notificationError;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (active == null) {
            active = true;
        }
        if (alertStatus == null || alertStatus.isBlank()) {
            alertStatus = Boolean.TRUE.equals(active) ? "ACTIVE" : "PAUSED";
        }
        if (notificationStatus == null || notificationStatus.isBlank()) {
            notificationStatus = "PENDING";
        }
    }
}
