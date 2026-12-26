package com.tomato.live.offer;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "rider_offers",
        uniqueConstraints = @UniqueConstraint(name = "uk_offer_active_order", columnNames = "active_order_key"),
        indexes = {
                @Index(name = "idx_offer_rider_status", columnList = "rider_id, status, expires_at"),
                @Index(name = "idx_offer_status_expires", columnList = "status, expires_at"),
                @Index(name = "idx_offer_order_rider", columnList = "order_id, rider_id")
        })
public class RiderOffer {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "order_id", length = 36, nullable = false)
    private String orderId;

    @Column(name = "rider_id", length = 36, nullable = false)
    private String riderId;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private OfferStatus status = OfferStatus.PENDING;

    @Column(name = "active_order_key", length = 36)
    private String activeOrderKey;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RiderOffer() {}

    public RiderOffer(String orderId, String riderId, Instant expiresAt) {
        this.id = UUID.randomUUID().toString();
        this.orderId = orderId;
        this.riderId = riderId;
        this.status = OfferStatus.PENDING;
        this.activeOrderKey = orderId;
        this.expiresAt = expiresAt;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getOrderId() { return orderId; }
    public String getRiderId() { return riderId; }
    public OfferStatus getStatus() { return status; }
    public String getActiveOrderKey() { return activeOrderKey; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRespondedAt() { return respondedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void closeWithStatus(OfferStatus nextStatus, Instant when) {
        this.status = nextStatus;
        this.activeOrderKey = null;
        this.respondedAt = when;
    }
}
