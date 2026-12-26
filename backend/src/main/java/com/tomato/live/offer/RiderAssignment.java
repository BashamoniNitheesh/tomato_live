package com.tomato.live.offer;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "rider_assignments",
        uniqueConstraints = @UniqueConstraint(name = "uk_assignment_active_order", columnNames = "active_order_key"),
        indexes = @Index(name = "idx_assignment_rider_status", columnList = "rider_id, status"))
public class RiderAssignment {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "order_id", length = 36, nullable = false)
    private String orderId;

    @Column(name = "rider_id", length = 36, nullable = false)
    private String riderId;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private AssignmentStatus status = AssignmentStatus.ACTIVE;

    @Column(name = "active_order_key", length = 36)
    private String activeOrderKey;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RiderAssignment() {}

    public RiderAssignment(String orderId, String riderId, Instant assignedAt) {
        this.id = UUID.randomUUID().toString();
        this.orderId = orderId;
        this.riderId = riderId;
        this.status = AssignmentStatus.ACTIVE;
        this.activeOrderKey = orderId;
        this.assignedAt = assignedAt;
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
    public AssignmentStatus getStatus() { return status; }
    public Instant getAssignedAt() { return assignedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getCancelledAt() { return cancelledAt; }

    public void complete(Instant when) {
        this.status = AssignmentStatus.COMPLETED;
        this.activeOrderKey = null;
        this.completedAt = when;
    }

    public void cancel(Instant when) {
        this.status = AssignmentStatus.CANCELLED;
        this.activeOrderKey = null;
        this.cancelledAt = when;
    }
}
