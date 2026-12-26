package com.tomato.live.payment;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

public final class PaymentDtos {

    private PaymentDtos() {}

    public record WebhookEventPayload(
            String id,
            String type,
            WebhookOrderData data
    ) {}

    public record WebhookOrderData(
            @JsonProperty("order_id") String orderId,
            BigDecimal amount
    ) {}

    public record WebhookResponse(
            String eventId,
            String orderId,
            String orderStatus,
            String paymentStatus
    ) {}
}
