package com.tomato.live.payment;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_webhook_events",
        uniqueConstraints = @UniqueConstraint(name = "uk_webhook_event_id", columnNames = "event_id"),
        indexes = @Index(name = "idx_webhook_order", columnList = "order_id"))
public class PaymentWebhookEvent {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "event_id", length = 150, nullable = false, unique = true)
    private String eventId;

    @Column(name = "event_type", length = 80, nullable = false)
    private String eventType;

    @Column(name = "order_id", length = 36, nullable = false)
    private String orderId;

    @Column(precision = 12, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(name = "signature_timestamp", nullable = false)
    private long signatureTimestamp;

    @Column(length = 30, nullable = false)
    private String status;

    @Column(name = "payload_hash", length = 64, nullable = false)
    private String payloadHash;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PaymentWebhookEvent() {}

    public PaymentWebhookEvent(
            String eventId,
            String eventType,
            String orderId,
            BigDecimal amount,
            long signatureTimestamp,
            String status,
            String payloadHash) {
        this.id = UUID.randomUUID().toString();
        this.eventId = eventId;
        this.eventType = eventType;
        this.orderId = orderId;
        this.amount = amount;
        this.signatureTimestamp = signatureTimestamp;
        this.status = status;
        this.payloadHash = payloadHash;
        Instant now = Instant.now();
        this.processedAt = now;
        this.createdAt = now;
    }

    public String getId() { return id; }
    public String getEventId() { return eventId; }
    public String getEventType() { return eventType; }
    public String getOrderId() { return orderId; }
    public BigDecimal getAmount() { return amount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
