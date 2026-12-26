package com.tomato.live.rider;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "riders", indexes = {
        @Index(name = "idx_riders_status_capacity", columnList = "status, active_order_count, max_capacity"),
        @Index(name = "idx_riders_last_seen", columnList = "status, last_seen_at")
})
public class Rider {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "user_id", length = 36, nullable = false, unique = true)
    private String userId;

    @Column(length = 120, nullable = false)
    private String name;

    @Column(length = 30)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private RiderStatus status = RiderStatus.OFFLINE;

    @Column(name = "max_capacity", nullable = false)
    private int maxCapacity;

    @Column(name = "active_order_count", nullable = false)
    private int activeOrderCount = 0;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Rider() {}

    public Rider(String userId, String name, String phone, int maxCapacity, RiderStatus initialStatus, Instant lastSeenAt) {
        this.id = UUID.randomUUID().toString();
        this.userId = userId;
        this.name = name;
        this.phone = phone;
        this.maxCapacity = maxCapacity;
        this.activeOrderCount = 0;
        this.status = initialStatus;
        this.lastSeenAt = lastSeenAt;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public String getUserId() { return userId; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public RiderStatus getStatus() { return status; }
    public int getMaxCapacity() { return maxCapacity; }
    public int getActiveOrderCount() { return activeOrderCount; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setStatus(RiderStatus status) { this.status = status; }
    public void setMaxCapacity(int maxCapacity) { this.maxCapacity = maxCapacity; }
    public void setActiveOrderCount(int activeOrderCount) { this.activeOrderCount = activeOrderCount; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }

    public boolean hasRemainingCapacity() {
        return status == RiderStatus.ONLINE && activeOrderCount < maxCapacity;
    }
}
