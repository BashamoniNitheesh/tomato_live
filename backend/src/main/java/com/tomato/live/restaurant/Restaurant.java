package com.tomato.live.restaurant;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "restaurants", indexes = @Index(name = "idx_restaurants_open", columnList = "is_open"))
public class Restaurant {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    @Column(name = "user_id", length = 36, nullable = false, unique = true)
    private String userId;

    @Column(length = 150, nullable = false)
    private String name;

    @Column(length = 30)
    private String phone;

    @Column(length = 500, nullable = false)
    private String address;

    @Column(nullable = false)
    private double lat;

    @Column(nullable = false)
    private double lng;

    @Column(length = 100)
    private String cuisine;

    @Column(name = "menu_json", columnDefinition = "TEXT")
    private String menuJson;

    @Column(name = "is_open", nullable = false)
    private boolean open = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Restaurant() {}

    public Restaurant(String userId, String name, String phone, String address, double lat, double lng, String cuisine, String menuJson) {
        this.id = UUID.randomUUID().toString();
        this.userId = userId;
        this.name = name;
        this.phone = phone;
        this.address = address;
        this.lat = lat;
        this.lng = lng;
        this.cuisine = cuisine;
        this.menuJson = menuJson;
        this.open = true;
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
    public String getAddress() { return address; }
    public double getLat() { return lat; }
    public double getLng() { return lng; }
    public String getCuisine() { return cuisine; }
    public String getMenuJson() { return menuJson; }
    public boolean isOpen() { return open; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setName(String name) { this.name = name; }
    public void setPhone(String phone) { this.phone = phone; }
    public void setAddress(String address) { this.address = address; }
    public void setLat(double lat) { this.lat = lat; }
    public void setLng(double lng) { this.lng = lng; }
    public void setCuisine(String cuisine) { this.cuisine = cuisine; }
    public void setMenuJson(String menuJson) { this.menuJson = menuJson; }
    public void setOpen(boolean open) { this.open = open; }
}
