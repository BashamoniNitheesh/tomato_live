package com.tomato.live.security;

import com.tomato.live.auth.Role;
import com.tomato.live.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private final SecretKey signingKey;
    private final long expirationSeconds;

    public JwtService(AppProperties properties) {
        this.expirationSeconds = properties.getSecurity().getJwtExpirationSeconds();
        String configured = properties.getSecurity().getJwtSecret();
        if (configured == null || configured.isBlank()) {
            byte[] randomBytes = new byte[32];
            new SecureRandom().nextBytes(randomBytes);
            this.signingKey = Keys.hmacShaKeyFor(randomBytes);
            log.warn("JWT_SECRET is not set; generated an ephemeral runtime signing key.");
        } else {
            byte[] raw = configured.getBytes(StandardCharsets.UTF_8);
            if (raw.length < 32) {
                raw = sha256(raw);
            }
            this.signingKey = Keys.hmacShaKeyFor(raw);
        }
    }

    public String generateToken(String userId, String email, Role role, String actorId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId)
                .claim("email", email)
                .claim("role", role.name())
                .claim("actorId", actorId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(signingKey)
                .compact();
    }

    public AuthenticatedPrincipal parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String userId = claims.getSubject();
        String email = claims.get("email", String.class);
        Role role = Role.valueOf(claims.get("role", String.class));
        String actorId = claims.get("actorId", String.class);
        return new AuthenticatedPrincipal(userId, email, role, actorId);
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to hash JWT secret", ex);
        }
    }
}
