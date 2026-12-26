package com.tomato.live.evaluation;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public final class EvalDtos {

    private EvalDtos() {}

    public record NearCoordinates(
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double lat,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double lng
    ) {}

    public record CreateActorsRequest(
            @Min(0) @Max(1000) int riders,
            @Min(0) @Max(500) int restaurants,
            @Min(0) @Max(1000) int customers,
            @NotNull @Valid NearCoordinates near,
            @Min(1) @Max(20) @JsonProperty("rider_capacity") @JsonAlias("riderCapacity") Integer riderCapacity
    ) {}

    public record EvalRiderActor(String id, String token, int capacity) {}
    public record EvalActor(String id, String token) {}

    public record CreateActorsResponse(
            List<EvalRiderActor> riders,
            List<EvalActor> restaurants,
            List<EvalActor> customers
    ) {}
}
