package com.tomato.live.support;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class SupportDtos {

    private SupportDtos() {}

    public record SupportAskRequest(
            @JsonAlias("order_id") @Size(max = 64) String orderId,
            @NotBlank @Size(max = 500) String question
    ) {}

    public record RiderLocationToolResult(
            boolean available,
            String riderId,
            String riderStatus,
            Double lat,
            Double lng,
            Double speed,
            Instant updatedAt
    ) {}

    public record TimelineEvent(
            String fromStatus,
            String toStatus,
            String changedBy,
            String reason,
            Instant timestamp
    ) {}

    public record DelayClassificationResult(
            boolean delayed,
            DelayCategory category,
            long elapsedMinutes,
            String reason
    ) {}

    public record SupportAskResponse(
            String orderId,
            boolean found,
            String status,
            BigDecimal total,
            DelayCategory delayCategory,
            boolean delayed,
            Integer etaMinutes,
            RiderLocationToolResult riderLocation,
            List<TimelineEvent> timeline,
            List<String> toolsInvoked,
            String answer
    ) {}

    public record AdminAnalyticsResponse(
            long totalOrders,
            Map<String, Long> ordersByStatus,
            long totalRiders,
            long onlineRiders,
            long offlineRiders,
            int totalRiderCapacity,
            int usedRiderCapacity,
            long pendingOffers,
            long activeAssignments,
            Map<String, Long> delayBreakdown,
            List<DelayedOrderSummary> delayedOrders
    ) {}

    public record DelayedOrderSummary(
            String orderId,
            String status,
            DelayCategory category,
            long elapsedMinutes,
            String reason
    ) {}
}
