package com.tomato.live.auth;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.*;

public final class AuthDtos {

    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Size(min = 6, max = 100) String password,
            Role role,
            @JsonAlias("fullName") @Size(max = 120) String name,
            @Size(max = 30) String phone,
            @Size(max = 500) String address,
            String cuisine,
            Double lat,
            Double lng,
            @Min(1) @Max(20) Integer capacity
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    public record AuthResponse(
            String token,
            String tokenType,
            String userId,
            String email,
            Role role,
            String actorId,
            String name
    ) {}
}
