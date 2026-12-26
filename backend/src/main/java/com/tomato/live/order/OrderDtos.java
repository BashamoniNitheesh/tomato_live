package com.tomato.live.order;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class OrderDtos {

    private OrderDtos() {}

    public record OrderItemRequest(
            @NotBlank @Size(max = 150) @JsonAlias({"itemName", "item_name"}) String name,
            @Min(1) @Max(100) @JsonAlias("qty") int quantity,
            @NotNull @DecimalMin("0.01") @JsonAlias({"unitPrice", "unit_price"}) BigDecimal price
    ) {}

    public record CreateOrderRequest(
            @NotBlank @Size(max = 64) @JsonAlias("restaurant_id") String restaurantId,
            @Size(max = 64) @JsonAlias("customer_id") String customerId,
            @Size(max = 500) @JsonAlias("delivery_address") String deliveryAddress,
            @DecimalMin("-90.0") @DecimalMax("90.0") @JsonAlias({"delivery_lat", "lat", "latitude"}) Double deliveryLat,
            @DecimalMin("-180.0") @DecimalMax("180.0") @JsonAlias({"delivery_lng", "lng", "longitude"}) Double deliveryLng,
            @DecimalMin("0.01") @JsonAlias("amount") BigDecimal total,
            @Valid List<OrderItemRequest> items
    ) {}

    public record UpdateOrderStatusRequest(
            @NotNull OrderStatus status,
            @Size(max = 500) String reason
    ) {}

    public record OrderItemView(
            String id,
            String name,
            int quantity,
            BigDecimal price,
            BigDecimal lineTotal
    ) {}

    public record TimelineEntryView(
            OrderStatus fromStatus,
            OrderStatus toStatus,
            String changedBy,
            String reason,
            Instant timestamp
    ) {}

    public record OrderView(
            String id,
            OrderStatus status,
            BigDecimal total,
            PaymentStatus paymentStatus,
            String customerId,
            String restaurantId,
            String riderId,
            String deliveryAddress,
            double deliveryLat,
            double deliveryLng,
            Instant placedAt,
            Instant acceptedAt,
            Instant readyAt,
            Instant assignedAt,
            Instant pickedUpAt,
            Instant deliveredAt,
            Instant cancelledAt,
            Instant createdAt,
            Instant updatedAt,
            List<OrderItemView> items,
            List<TimelineEntryView> timeline
    ) {}
}
