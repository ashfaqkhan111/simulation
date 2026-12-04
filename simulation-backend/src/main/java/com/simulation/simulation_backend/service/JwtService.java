package com.simulation.simulation_backend.service;

import com.simulation.simulation_backend.entity.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(@Value("${app.jwt.secret}") String secret, @Value("${app.jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.expirationMs = expirationMs;
    }

    public String generateToken(Long userId, String username) {
        return generateToken(userId, username, UserRole.STUDENT);
    }

    public String generateToken(Long userId, String username, UserRole role) {
        Instant now = Instant.now();
        UserRole effectiveRole = role != null ? role : UserRole.STUDENT;

        return Jwts.builder()
                .subject(userId.toString())
                .claim("username", username)
                .claim("role", effectiveRole.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMs)))
                .signWith(key)
                .compact();
    }

    public Claims extractAllClaims(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public Long extractUserId(String token) {
        return Long.parseLong(extractAllClaims(token).getSubject());
    }

    public UserRole extractRole(String token) {
        Object roleClaim = extractAllClaims(token).get("role");
        if (roleClaim == null) {
            return UserRole.STUDENT;
        }
        try {
            return UserRole.valueOf(roleClaim.toString());
        } catch (IllegalArgumentException ex) {
            return UserRole.STUDENT;
        }
    }

    public boolean isValid(String token) {
        try {
            extractUserId(token);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }
}
