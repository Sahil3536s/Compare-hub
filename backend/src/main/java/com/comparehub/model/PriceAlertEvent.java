package com.comparehub.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "price_alert_events", indexes = {
    @Index(name = "idx_price_alert_events_alert_created", columnList = "alert_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceAlertEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "alert_id", nullable = false)
    private PriceAlert alert;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "event_type", nullable = false, length = 40)
    private String eventType;

    @Column(name = "observed_price", precision = 12, scale = 2)
    private BigDecimal observedPrice;

    @Column(name = "merchant", length = 100)
    private String merchant;

    @Column(name = "product_url", length = 2000)
    private String productUrl;

    @Column(name = "channel", length = 30)
    private String channel;

    @Column(name = "delivery_status", length = 40)
    private String deliveryStatus;

    @Column(name = "message", length = 500)
    private String message;

    @Column(name = "retry_count", nullable = false)
    @Builder.Default
    private Integer retryCount = 0;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
