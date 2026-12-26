package com.tomato.live.tracking;

import java.time.Instant;

public record TrackingPayload(
        String orderId,
        String status,
        String riderId,
        Double lat,
        Double lng,
        Integer etaMinutes,
        Instant lastLocationUpdatedAt,
        String trackingStatus
) {}
