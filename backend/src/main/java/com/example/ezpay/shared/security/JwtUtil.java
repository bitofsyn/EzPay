package com.example.ezpay.shared.security;

import com.example.ezpay.model.user.User;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
public class JwtUtil {
    private static final Pattern KEY_ID_PATTERN = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final String currentKeyId;
    private final SecretKey currentKey;
    private final JwtParser parser;
    private final long accessTokenMillis;

    public JwtUtil(
            @Value("${app.jwt.secret-base64}") String secretBase64,
            @Value("${app.jwt.key-id:primary}") String keyId,
            @Value("${app.jwt.previous-keys-base64:}") String previousKeysBase64,
            @Value("${app.jwt.access-token-seconds:900}") long accessTokenSeconds
    ) {
        validateKeyId(keyId);
        this.currentKeyId = keyId;
        this.currentKey = decodeKey(secretBase64, "current");

        Map<String, SecretKey> verificationKeys = new LinkedHashMap<>();
        verificationKeys.put(currentKeyId, currentKey);
        parsePreviousKeys(previousKeysBase64, verificationKeys);
        this.parser = Jwts.parser()
                .keyLocator(header -> {
                    Object rawKeyId = header.get("kid");
                    // kid 도입 전 발급된 토큰은 현재 키로 검증한다. 첫 배포 후 Access Token 만료시간을
                    // 기다린 다음 실제 키를 교체해야 기존 무-kid 토큰이 중단되지 않는다.
                    if (rawKeyId == null) {
                        return currentKey;
                    }
                    SecretKey verificationKey = verificationKeys.get(rawKeyId.toString());
                    if (verificationKey == null) {
                        throw new UnsupportedJwtException("Unknown JWT key id");
                    }
                    return verificationKey;
                })
                .build();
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
                .header().keyId(currentKeyId).and()
                .subject(user.getEmail())
                .id(UUID.randomUUID().toString())
                .claim("userId", user.getUserId())
                .claim("role", user.getRole().name())
                .claim("tokenType", "access")
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(currentKey)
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

    private void parsePreviousKeys(String configuredKeys, Map<String, SecretKey> verificationKeys) {
        if (configuredKeys == null || configuredKeys.isBlank()) {
            return;
        }
        for (String entry : configuredKeys.split(";")) {
            if (entry.isBlank()) {
                continue;
            }
            int separator = entry.indexOf(':');
            if (separator <= 0 || separator == entry.length() - 1) {
                throw new IllegalStateException("JWT previous key entry must use kid:base64 format");
            }
            String keyId = entry.substring(0, separator).trim();
            String secretBase64 = entry.substring(separator + 1).trim();
            validateKeyId(keyId);
            if (verificationKeys.containsKey(keyId)) {
                throw new IllegalStateException("JWT key ids must be unique");
            }
            verificationKeys.put(keyId, decodeKey(secretBase64, "previous"));
        }
    }

    private SecretKey decodeKey(String secretBase64, String keyType) {
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(secretBase64);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("JWT " + keyType + " signing key must be valid Base64", e);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT " + keyType + " signing key must contain at least 32 bytes");
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    private void validateKeyId(String keyId) {
        if (keyId == null || !KEY_ID_PATTERN.matcher(keyId).matches()) {
            throw new IllegalStateException("JWT key id must contain 1-64 letters, digits, dots, underscores, or hyphens");
        }
    }
}
