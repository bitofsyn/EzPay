package com.example.ezpay.shared.security;

import com.example.ezpay.model.user.User;
import com.example.ezpay.shared.common.enums.Role;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String KEY_ID = "key-2026-12";

    @Test
    void tokenRemainsValidAfterJwtUtilIsRecreatedWithSameKey() {
        JwtUtil issuer = jwt(KEY, KEY_ID, "");
        JwtUtil afterRestart = jwt(KEY, KEY_ID, "");

        String token = issuer.generateToken(user());

        assertTrue(afterRestart.validateToken(token));
        assertEquals("user@ezpay.test", afterRestart.getEmailFromToken(token));
    }

    @Test
    void tokenIsRejectedByDifferentKey() {
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        String token = jwt(KEY, KEY_ID, "").generateToken(user());

        assertFalse(jwt(Base64.getEncoder().encodeToString(otherKey), KEY_ID, "").validateToken(token));
    }

    @Test
    void invalidOrShortKeyFailsFast() {
        assertThrows(IllegalStateException.class, () -> jwt("not-base64", KEY_ID, ""));
        assertThrows(IllegalStateException.class,
                () -> jwt(Base64.getEncoder().encodeToString(new byte[16]), KEY_ID, ""));
    }

    @Test
    void newTokenContainsCurrentKeyId() {
        JwtUtil jwtUtil = jwt(KEY, KEY_ID, "");
        String token = jwtUtil.generateToken(user());

        assertEquals(KEY_ID, Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(KEY)))
                .build()
                .parseSignedClaims(token)
                .getHeader()
                .getKeyId());
    }

    @Test
    void tokenSignedWithPreviousKeyRemainsValidAfterRotation() {
        byte[] nextKeyBytes = new byte[32];
        nextKeyBytes[0] = 2;
        String nextKey = Base64.getEncoder().encodeToString(nextKeyBytes);
        String oldToken = jwt(KEY, "old-key", "").generateToken(user());
        JwtUtil rotated = jwt(nextKey, "new-key", "old-key:" + KEY);

        assertTrue(rotated.validateToken(oldToken));
        assertEquals("user@ezpay.test", rotated.getEmailFromToken(oldToken));
    }

    @Test
    void tokenWithUnknownKeyIdIsRejected() {
        byte[] unknownKeyBytes = new byte[32];
        unknownKeyBytes[0] = 3;
        String token = jwt(Base64.getEncoder().encodeToString(unknownKeyBytes), "unknown-key", "")
                .generateToken(user());

        assertFalse(jwt(KEY, KEY_ID, "").validateToken(token));
    }

    @Test
    void legacyTokenWithoutKeyIdUsesCurrentKeyDuringMigration() {
        String legacyToken = Jwts.builder()
                .subject("legacy@ezpay.test")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(KEY)))
                .compact();

        JwtUtil migrated = jwt(KEY, KEY_ID, "");

        assertTrue(migrated.validateToken(legacyToken));
        assertEquals("legacy@ezpay.test", migrated.getEmailFromToken(legacyToken));
    }

    @Test
    void malformedPreviousKeysAndDuplicateIdsFailFast() {
        assertThrows(IllegalStateException.class, () -> jwt(KEY, KEY_ID, "missing-separator"));
        assertThrows(IllegalStateException.class, () -> jwt(KEY, KEY_ID, KEY_ID + ":" + KEY));
        assertThrows(IllegalStateException.class, () -> jwt(KEY, "invalid key id", ""));
    }

    private JwtUtil jwt(String key, String keyId, String previousKeys) {
        return new JwtUtil(key, keyId, previousKeys, 900);
    }

    private User user() {
        User user = new User();
        user.setUserId(1L);
        user.setEmail("user@ezpay.test");
        user.setRole(Role.USER);
        return user;
    }
}
