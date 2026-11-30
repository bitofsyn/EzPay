package com.example.ezpay.shared.security;

import com.example.ezpay.model.user.User;
import com.example.ezpay.shared.common.enums.Role;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void tokenRemainsValidAfterJwtUtilIsRecreatedWithSameKey() {
        JwtUtil issuer = new JwtUtil(KEY, 900);
        JwtUtil afterRestart = new JwtUtil(KEY, 900);

        String token = issuer.generateToken(user());

        assertTrue(afterRestart.validateToken(token));
        assertEquals("user@ezpay.test", afterRestart.getEmailFromToken(token));
    }

    @Test
    void tokenIsRejectedByDifferentKey() {
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        String token = new JwtUtil(KEY, 900).generateToken(user());

        assertFalse(new JwtUtil(Base64.getEncoder().encodeToString(otherKey), 900).validateToken(token));
    }

    @Test
    void invalidOrShortKeyFailsFast() {
        assertThrows(IllegalStateException.class, () -> new JwtUtil("not-base64", 900));
        assertThrows(IllegalStateException.class,
                () -> new JwtUtil(Base64.getEncoder().encodeToString(new byte[16]), 900));
    }

    private User user() {
        User user = new User();
        user.setUserId(1L);
        user.setEmail("user@ezpay.test");
        user.setRole(Role.USER);
        return user;
    }
}
