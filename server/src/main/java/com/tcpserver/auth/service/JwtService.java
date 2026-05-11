package com.websocket.auth.service;

import com.websocket.config.WsProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

/**
 * Service for JWT generation and validation.
 */
@Service
public class JwtService {

    private static final Logger logger = LoggerFactory.getLogger(JwtService.class);
    private static final long EXPIRY_MS = 60 * 1 * 1_000L; // 1 minute (for testing session expiry)

    private final SecretKey signingKey;

    public JwtService(WsProperties properties) {
        this.signingKey = Keys.hmacShaKeyFor(properties.getJwtSecret().getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(String username, String org, String clientId) {
        return Jwts.builder()
                .header().add("typ", "JWT").and()
                .claims(Map.of(
                        "username", username,
                        "org", org,
                        "client_id", clientId,
                        "jti", UUID.randomUUID().toString()
                ))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + EXPIRY_MS))
                .signWith(signingKey)
                .compact();
    }

    public Claims parseToken(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (Exception e) {
            logger.error("JWT validation failed: {}", e.getMessage());
            return null;
        }
    }
}
