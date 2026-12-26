package com.tomato.live.security;

import com.tomato.live.auth.Role;

public record AuthenticatedPrincipal(
        String userId,
        String email,
        Role role,
        String actorId
) {
    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
