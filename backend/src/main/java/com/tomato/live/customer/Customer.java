package com.tomato.live.customer;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customers")
public class Customer {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "user_id", length = 36, nullable = false, unique = true)
    private String userId;

    @Column(length = 120, nullable = false)
    private String name;

    @Column(length = 30)
    private String phone;

    @Column(name = "default_address", length = 500)
    private String defaultAddress;

    @Column(name = "default_lat")
    private Double defaultLat;

    @Column(name = "default_lng")
    private Double defaultLng;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Customer() {}

    public Customer(String userId, String name, String phone, String defaultAddress, Double defaultLat, Double defaultLng) {
        this.id = UUID.randomUUID().toString();
        this.userId = userId;
        this.name = name;
        this.phone = phone;
        this.defaultAddress = defaultAddress;
        this.defaultLat = defaultLat;
        this.defaultLng = defaultLng;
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
    public String getDefaultAddress() { return defaultAddress; }
    public Double getDefaultLat() { return defaultLat; }
    public Double getDefaultLng() { return defaultLng; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setName(String name) { this.name = name; }
    public void setPhone(String phone) { this.phone = phone; }
    public void setDefaultAddress(String defaultAddress) { this.defaultAddress = defaultAddress; }
    public void setDefaultLat(Double defaultLat) { this.defaultLat = defaultLat; }
    public void setDefaultLng(Double defaultLng) { this.defaultLng = defaultLng; }
}
