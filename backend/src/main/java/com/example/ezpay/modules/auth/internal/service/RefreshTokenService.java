package com.example.ezpay.modules.auth.internal.service;

import com.example.ezpay.model.user.RefreshToken;
import com.example.ezpay.model.user.User;
import com.example.ezpay.modules.auth.api.dto.LoginResponse;
import com.example.ezpay.modules.auth.api.dto.RefreshSession;
import com.example.ezpay.repository.user.RefreshTokenRepository;
import com.example.ezpay.repository.user.UserRepository;
import com.example.ezpay.shared.common.enums.Status;
import com.example.ezpay.shared.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final JwtUtil jwtUtil;

    @Value("${app.auth.refresh-token.lifetime-days:14}")
    private long lifetimeDays;

    @Transactional
    public RefreshSession issueForEmail(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadCredentialsException("사용자를 찾을 수 없습니다."));
        return issue(user, UUID.randomUUID().toString());
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public RefreshSession rotate(String rawToken, String csrfToken) {
        if (rawToken == null || csrfToken == null) {
            throw new BadCredentialsException("갱신 토큰이 없습니다.");
        }
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash(rawToken))
                .orElseThrow(() -> new BadCredentialsException("유효하지 않은 갱신 토큰입니다."));
        Instant now = Instant.now();
        if (stored.getExpiresAt().isBefore(now)
                || !MessageDigest.isEqual(hash(csrfToken).getBytes(StandardCharsets.US_ASCII),
                stored.getCsrfHash().getBytes(StandardCharsets.US_ASCII))
                || stored.getUser().getStatus() != Status.ACTIVE) {
            throw new BadCredentialsException("유효하지 않은 갱신 토큰입니다.");
        }
        if (stored.getRevokedAt() != null) {
            revokeFamily(stored.getFamilyId(), now);
            throw new BadCredentialsException("재사용된 갱신 토큰입니다. 다시 로그인해주세요.");
        }
        stored.setLastUsedAt(now);
        stored.setRevokedAt(now);
        return issue(stored.getUser(), stored.getFamilyId());
    }

    @Transactional
    public void revoke(String rawToken, String csrfToken) {
        if (rawToken == null || csrfToken == null) return;
        refreshTokenRepository.findByTokenHash(hash(rawToken)).ifPresent(stored -> {
            if (MessageDigest.isEqual(hash(csrfToken).getBytes(StandardCharsets.US_ASCII),
                    stored.getCsrfHash().getBytes(StandardCharsets.US_ASCII))) {
                revokeFamily(stored.getFamilyId(), Instant.now());
            }
        });
    }

    private RefreshSession issue(User user, String familyId) {
        String rawToken = randomToken();
        String csrfToken = randomToken();
        Instant now = Instant.now();
        RefreshToken stored = new RefreshToken();
        stored.setUser(user);
        stored.setFamilyId(familyId);
        stored.setTokenHash(hash(rawToken));
        stored.setCsrfHash(hash(csrfToken));
        stored.setCreatedAt(now);
        stored.setExpiresAt(now.plus(lifetimeDays, ChronoUnit.DAYS));
        refreshTokenRepository.save(stored);

        LoginResponse response = new LoginResponse(jwtUtil.generateToken(user), user.getUserId(),
                user.getEmail(), user.getName(), user.getRole(), csrfToken);
        return new RefreshSession(rawToken, csrfToken, response);
    }

    private void revokeFamily(String familyId, Instant now) {
        refreshTokenRepository.findAllByFamilyId(familyId).stream()
                .filter(token -> token.getRevokedAt() == null)
                .forEach(token -> token.setRevokedAt(now));
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
