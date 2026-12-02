package com.example.ezpay.modules.auth.internal.service;

import com.example.ezpay.repository.user.OAuthStateRepository;
import com.example.ezpay.repository.user.RefreshTokenRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AuthenticationDataCleanupServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T00:00:00Z");

    @Test
    void deletesOnlyDataOlderThanConfiguredRetention() {
        OAuthStateRepository oauthStates = mock(OAuthStateRepository.class);
        RefreshTokenRepository refreshTokens = mock(RefreshTokenRepository.class);
        AuthenticationDataCleanupService service = new AuthenticationDataCleanupService(
                oauthStates,
                refreshTokens,
                Clock.fixed(NOW, ZoneOffset.UTC),
                Duration.ofHours(24),
                Duration.ofDays(7));

        service.cleanupExpiredAuthenticationData();

        verify(oauthStates).deleteExpiredBefore(NOW.minus(Duration.ofHours(24)));
        verify(refreshTokens).deleteExpiredBefore(NOW.minus(Duration.ofDays(7)));
    }

    @Test
    void rejectsNegativeRetention() {
        assertThrows(IllegalArgumentException.class, () -> new AuthenticationDataCleanupService(
                mock(OAuthStateRepository.class),
                mock(RefreshTokenRepository.class),
                Clock.fixed(NOW, ZoneOffset.UTC),
                Duration.ofHours(-1),
                Duration.ZERO));
    }
}
