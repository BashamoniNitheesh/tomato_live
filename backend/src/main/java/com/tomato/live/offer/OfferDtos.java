package com.tomato.live.offer;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public final class OfferDtos {

    private OfferDtos() {}

    public record OfferItem(
            @JsonProperty("offer_id") String offerId,
            @JsonProperty("order_id") String orderId,
            @JsonProperty("rider_id") String riderId,
            @JsonProperty("restaurant_id") String restaurantId,
            @JsonProperty("delivery_address") String deliveryAddress,
            @JsonProperty("expires_at") Instant expiresAt,
            String status
    ) {}

    public record RiderOffersResponse(List<OfferItem> offers) {}

    public record OfferAcceptResponse(
            @JsonProperty("offer_id") String offerId,
            @JsonProperty("order_id") String orderId,
            @JsonProperty("rider_id") String riderId,
            String status,
            @JsonProperty("order_status") String orderStatus,
            @JsonProperty("assigned_at") Instant assignedAt
    ) {}
}
