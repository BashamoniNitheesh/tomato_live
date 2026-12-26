package com.tomato.live.location;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public final class LocationDtos {

    private LocationDtos() {}

    public record LocationPingRequest(
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") @JsonAlias("latitude") Double lat,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") @JsonAlias("longitude") Double lng,
            @DecimalMin("0.0") @DecimalMax("360.0") Double heading,
            @DecimalMin("0.0") @DecimalMax("300.0") Double speed
    ) {}

    public record RiderGeoSnapshot(
            String riderId,
            double lat,
            double lng,
            Double heading,
            Double speed,
            Instant updatedAt
    ) {}

    public record LocationPingResponse(
            String riderId,
            double lat,
            double lng,
            Double heading,
            Double speed,
            String status,
            Instant updatedAt
    ) {}
}
