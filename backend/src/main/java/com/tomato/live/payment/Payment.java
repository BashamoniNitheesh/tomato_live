package com.tomato.live.payment;

import com.tomato.live.order.PaymentStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments", uniqueConstraints = @UniqueConstraint(name = "uk_payments_order", columnNames = "order_id"))
public class Payment {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "order_id", length = 36, nullable = false, unique = true)
    private String orderId;

    @Column(precision = 12, scale = 2, nullable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private PaymentStatus status;

    @Column(name = "provider_event_id", length = 120)
    private String providerEventId;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Payment() {}

    public Payment(String orderId, BigDecimal amount, PaymentStatus status, String providerEventId, Instant paidAt) {
        this.id = UUID.randomUUID().toString();
        this.orderId = orderId;
        this.amount = amount;
        this.status = status;
        this.providerEventId = providerEventId;
        this.paidAt = paidAt;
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
    public BigDecimal getAmount() { return amount; }
    public PaymentStatus getStatus() { return status; }
    public String getProviderEventId() { return providerEventId; }
    public Instant getPaidAt() { return paidAt; }

    public void setStatus(PaymentStatus status) { this.status = status; }
    public void setProviderEventId(String providerEventId) { this.providerEventId = providerEventId; }
    public void setPaidAt(Instant paidAt) { this.paidAt = paidAt; }
}
