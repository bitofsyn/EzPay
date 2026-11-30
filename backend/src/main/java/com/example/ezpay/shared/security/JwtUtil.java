package com.example.ezpay.shared.security;

import com.example.ezpay.model.user.User;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.security.Key;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtUtil {
    private final Key key;
    private final JwtParser parser;
    private final long accessTokenMillis;

    public JwtUtil(
            @Value("${app.jwt.secret-base64}") String secretBase64,
            @Value("${app.jwt.access-token-seconds:900}") long accessTokenSeconds
    ) {
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(secretBase64);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("JWT signing key must be valid Base64", e);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT signing key must contain at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.parser = Jwts.parser().verifyWith((SecretKey) key).build();
        if (accessTokenSeconds <= 0) {
            throw new IllegalStateException("JWT access token lifetime must be positive");
        }
        this.accessTokenMillis = accessTokenSeconds * 1000L;
    }

    // 1. JWT 생성 메서드
    public String generateToken(User user) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + accessTokenMillis);

        return Jwts.builder()
                .subject(user.getEmail())
                .id(UUID.randomUUID().toString())
                .claim("userId", user.getUserId())
                .claim("role", user.getRole().name())
                .claim("tokenType", "access")
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(key)
                .compact();
    }

    // 토큰에서 role 추출
    public String getRoleFromToken(String token) {
        return parser.parseSignedClaims(token)
                .getPayload()
                .get("role", String.class);
    }

    // 2. 토큰에서 email 추출
    public String getEmailFromToken(String token) {
        return parser.parseSignedClaims(token)
                .getPayload()
                .getSubject();
    }

    // 3. 토큰 유효성 확인
    public boolean validateToken(String token) {
        try {
            parser.parseSignedClaims(token);
            return true;
        } catch (SecurityException | JwtException e) {
            return false;
        }
    }
}
