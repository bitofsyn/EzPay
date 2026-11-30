package com.example.ezpay.modules.auth.internal.service;

import com.example.ezpay.model.user.OAuthState;
import com.example.ezpay.repository.user.OAuthStateRepository;
import com.example.ezpay.shared.common.enums.AuthProvider;
import com.example.ezpay.shared.exception.OAuthAuthenticationException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;

@Service @RequiredArgsConstructor
public class OAuthStateService {
    private final OAuthStateRepository repository;
    private static final SecureRandom RANDOM = new SecureRandom();
    @Value("${app.frontend-base-url}") private String frontendBaseUrl;

    @Transactional
    public String create(AuthProvider provider, String redirectUri) {
        validateRedirect(provider, redirectUri);
        byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        OAuthState state = new OAuthState();
        state.setStateHash(hash(raw)); state.setProvider(provider); state.setRedirectUri(redirectUri);
        state.setExpiresAt(Instant.now().plus(5, ChronoUnit.MINUTES));
        repository.save(state);
        return raw;
    }

    @Transactional
    public void consume(AuthProvider provider, String raw, String redirectUri) {
        if (raw == null) throw new OAuthAuthenticationException("OAuth state가 없습니다.");
        OAuthState state = repository.findByStateHash(hash(raw))
                .orElseThrow(() -> new OAuthAuthenticationException("유효하지 않은 OAuth state입니다."));
        if (state.getUsedAt() != null || state.getExpiresAt().isBefore(Instant.now())
                || state.getProvider() != provider || !state.getRedirectUri().equals(redirectUri)) {
            throw new OAuthAuthenticationException("만료되었거나 재사용된 OAuth state입니다.");
        }
        validateRedirect(provider, redirectUri);
        state.setUsedAt(Instant.now());
    }

    private void validateRedirect(AuthProvider provider, String redirectUri) {
        String expected = frontendBaseUrl.replaceAll("/$", "") + "/oauth/callback/" + provider.name().toLowerCase();
        if (!expected.equals(redirectUri)) throw new OAuthAuthenticationException("허용되지 않은 OAuth redirect URI입니다.");
    }
    private String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
