package com.example.ezpay.modules.auth.internal.service;

import com.example.ezpay.repository.user.OAuthStateRepository;
import com.example.ezpay.repository.user.RefreshTokenRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * 만료된 인증 보조 데이터를 보존 기간 이후 일괄 삭제한다.
 *
 * <p>Refresh Token 재사용 탐지와 장애 분석에 필요한 기록을 만료 전까지 반드시 유지하고,
 * 만료 후에도 기본 7일간 추가로 남긴다.
 * OAuth state는 짧은 일회용 값이므로 만료 후 기본 24시간만 보존한다.</p>
 */
@Slf4j
@Service
public class AuthenticationDataCleanupService {

    private final OAuthStateRepository oauthStateRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;
    private final Duration oauthStateRetention;
    private final Duration refreshTokenRetention;

    @Autowired
    public AuthenticationDataCleanupService(
            OAuthStateRepository oauthStateRepository,
            RefreshTokenRepository refreshTokenRepository,
            @Value("${app.auth.cleanup.oauth-state-retention-hours:24}") long oauthStateRetentionHours,
            @Value("${app.auth.cleanup.refresh-token-retention-days:7}") long refreshTokenRetentionDays) {
        this(oauthStateRepository, refreshTokenRepository, Clock.systemUTC(),
                Duration.ofHours(oauthStateRetentionHours), Duration.ofDays(refreshTokenRetentionDays));
    }

    AuthenticationDataCleanupService(
            OAuthStateRepository oauthStateRepository,
            RefreshTokenRepository refreshTokenRepository,
            Clock clock,
            Duration oauthStateRetention,
            Duration refreshTokenRetention) {
        if (oauthStateRetention.isNegative() || refreshTokenRetention.isNegative()) {
            throw new IllegalArgumentException("Authentication data retention must not be negative");
        }
        this.oauthStateRepository = oauthStateRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.clock = clock;
        this.oauthStateRetention = oauthStateRetention;
        this.refreshTokenRetention = refreshTokenRetention;
    }

    @Scheduled(
            initialDelayString = "${app.auth.cleanup.initial-delay-ms:60000}",
            fixedDelayString = "${app.auth.cleanup.interval-ms:21600000}")
    @Transactional
    public void cleanupExpiredAuthenticationData() {
        Instant now = clock.instant();
        int oauthStates = oauthStateRepository.deleteExpiredBefore(now.minus(oauthStateRetention));
        int refreshTokens = refreshTokenRepository.deleteExpiredBefore(now.minus(refreshTokenRetention));

        if (oauthStates > 0 || refreshTokens > 0) {
            log.info("만료 인증 데이터 정리 완료: oauthStates={}, refreshTokens={}", oauthStates, refreshTokens);
        }
    }
}
