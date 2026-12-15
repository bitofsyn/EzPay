package com.example.ezpay.controller.auth;

import com.example.ezpay.modules.auth.api.dto.*;
import com.example.ezpay.modules.auth.api.facade.AuthFacade;
import com.example.ezpay.modules.auth.internal.service.RefreshTokenService;
import com.example.ezpay.modules.demo.DemoAccounts;
import com.example.ezpay.modules.systemlog.service.SystemLogger;
import com.example.ezpay.shared.common.dto.CommonResponse;
import com.example.ezpay.shared.common.enums.AuthProvider;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class AuthController {

    private static final String LOG_SERVICE = "AuthService";

    private final AuthFacade authFacade;
    private final SystemLogger systemLogger;
    private final RefreshTokenService refreshTokenService;
    private final com.example.ezpay.modules.auth.internal.service.OAuthStateService oauthStateService;

    @org.springframework.beans.factory.annotation.Value("${app.auth.cookie.secure:true}")
    private boolean cookieSecure;

    @org.springframework.beans.factory.annotation.Value("${app.auth.cookie.same-site:Strict}")
    private String cookieSameSite;

    @org.springframework.beans.factory.annotation.Value("${app.auth.refresh-token.cookie-secure:true}")
    private boolean refreshCookieSecure;

    @org.springframework.beans.factory.annotation.Value("${app.auth.refresh-token.cookie-same-site:None}")
    private String refreshCookieSameSite;

    @org.springframework.beans.factory.annotation.Value("${app.auth.refresh-token.lifetime-days:14}")
    private long refreshLifetimeDays;

    /**
     * 회원가입
     */
    @PostMapping("/signup")
    public ResponseEntity<CommonResponse<RegisterResponse>> signup(@Valid @RequestBody RegisterRequest request) {
        RegisterResponse response = authFacade.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new CommonResponse<>("success", response, "회원가입이 완료되었습니다."));
    }

    /**
     * 로그인
     */
    @PostMapping("/login")
    public ResponseEntity<CommonResponse<LoginResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        String ip = extractClientIp(httpRequest);
        String device = parseDeviceInfo(httpRequest);

        LoginResponse authenticated = authFacade.login(request, ip, device);
        RefreshSession session = refreshTokenService.issueForEmail(authenticated.getEmail());
        LoginResponse response = session.loginResponse();

        // JWT를 httpOnly 쿠키로 설정
        addJwtCookie(httpResponse, response.getToken());
        addRefreshCookie(httpResponse, session.refreshToken());

        return ResponseEntity.ok(new CommonResponse<>("success", response, "로그인 성공"));
    }

    /**
     * 둘러보기: 비밀번호 없이 체험 계정 세션을 발급한다 (ezpay.demo.login-enabled=true 일 때만).
     */
    @PostMapping("/demo/login")
    public ResponseEntity<CommonResponse<LoginResponse>> demoLogin(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        LoginResponse authenticated = authFacade.demoLogin(extractClientIp(httpRequest), parseDeviceInfo(httpRequest));
        RefreshSession session = refreshTokenService.issueForEmail(authenticated.getEmail());
        LoginResponse response = session.loginResponse();

        addJwtCookie(httpResponse, response.getToken());
        addRefreshCookie(httpResponse, session.refreshToken());

        return ResponseEntity.ok(new CommonResponse<>("success", response, "둘러보기 로그인 성공"));
    }

    /**
     * 소셜 로그인 (카카오/네이버)
     * 프론트가 제공자에게 받은 authorization code 를 전달하면, 백엔드가 토큰 교환·회원 식별/생성 후
     * 일반 로그인과 동일한 형태(JWT 포함)로 응답한다.
     */
    @PostMapping("/oauth/{provider}/login")
    public ResponseEntity<CommonResponse<LoginResponse>> oauthLogin(
            @PathVariable String provider,
            @Valid @RequestBody OAuthLoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        AuthProvider authProvider = parseSocialProvider(provider);

        String ip = extractClientIp(httpRequest);
        String device = parseDeviceInfo(httpRequest);

        LoginResponse authenticated = authFacade.oauthLogin(authProvider, request, ip, device);
        RefreshSession session = refreshTokenService.issueForEmail(authenticated.getEmail());
        LoginResponse response = session.loginResponse();

        // 일반 로그인과 동일하게 JWT 쿠키 설정
        addJwtCookie(httpResponse, response.getToken());
        addRefreshCookie(httpResponse, session.refreshToken());

        return ResponseEntity.ok(new CommonResponse<>("success", response, "소셜 로그인 성공"));
    }

    @PostMapping("/oauth/{provider}/prepare")
    public ResponseEntity<CommonResponse<java.util.Map<String, String>>> prepareOAuth(
            @PathVariable String provider, @RequestParam String redirectUri) {
        AuthProvider authProvider = parseSocialProvider(provider);
        String state = oauthStateService.create(authProvider, redirectUri);
        return ResponseEntity.ok(new CommonResponse<>("success", java.util.Map.of("state", state), "OAuth 준비 완료"));
    }

    // 경로변수(provider) → AuthProvider 변환. 지원하지 않는 값은 400.
    private AuthProvider parseSocialProvider(String provider) {
        try {
            AuthProvider parsed = AuthProvider.valueOf(provider.toUpperCase());
            if (parsed == AuthProvider.LOCAL) {
                throw new IllegalArgumentException();
            }
            return parsed;
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("지원하지 않는 소셜 로그인 제공자입니다: " + provider);
        }
    }

    // JWT를 httpOnly 쿠키로 세팅 (일반/소셜 로그인 공통)
    private void addJwtCookie(HttpServletResponse httpResponse, String token) {
        ResponseCookie jwtCookie = ResponseCookie.from("jwt", token)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/")
                .maxAge(15 * 60)
                .build();
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, jwtCookie.toString());
    }

    private void addRefreshCookie(HttpServletResponse response, String token) {
        ResponseCookie cookie = ResponseCookie.from("refresh_token", token)
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite(refreshCookieSameSite)
                .path("/users")
                .maxAge(refreshLifetimeDays * 24 * 60 * 60)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from("refresh_token", "")
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite(refreshCookieSameSite)
                .path("/users")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @PostMapping("/token/refresh")
    public ResponseEntity<CommonResponse<LoginResponse>> refresh(
            @CookieValue(name = "refresh_token", required = false) String refreshToken,
            @RequestHeader(name = "X-CSRF-Token", required = false) String csrfToken,
            HttpServletResponse response) {
        RefreshSession session = refreshTokenService.rotate(refreshToken, csrfToken);
        addRefreshCookie(response, session.refreshToken());
        return ResponseEntity.ok(new CommonResponse<>("success", session.loginResponse(), "토큰 갱신 성공"));
    }

    /**
     * 로그아웃
     */
    @PostMapping("/logout")
    public ResponseEntity<CommonResponse<Void>> logout(
            @CookieValue(name = "refresh_token", required = false) String refreshToken,
            @RequestHeader(name = "X-CSRF-Token", required = false) String csrfToken,
            HttpServletResponse httpResponse) {
        refreshTokenService.revoke(refreshToken, csrfToken);
        // JWT 쿠키 삭제
        ResponseCookie jwtCookie = ResponseCookie.from("jwt", "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/")
                .maxAge(0)
                .build();
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, jwtCookie.toString());
        clearRefreshCookie(httpResponse);

        // 시스템 로그: 로그아웃(INFO). JWT 필터가 세팅한 인증 주체(email)를 읽어 기록한다.
        // 둘러보기 체험 계정의 로그아웃은 남기지 않는다.
        String user = currentUser();
        if (!DemoAccounts.isDemoEmail(user)) {
            systemLogger.info(LOG_SERVICE, "로그아웃: " + user);
        }

        return ResponseEntity.ok(new CommonResponse<>("success", null, "로그아웃 성공"));
    }

    // 현재 인증된 사용자 식별자(email)를 반환한다. 토큰이 없거나 익명이면 "알 수 없음".
    private String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return "알 수 없음";
        }
        return auth.getName();
    }

    /**
     * 이메일 찾기
     */
    @PostMapping("/find-email")
    public ResponseEntity<CommonResponse<FindEmailResponse>> findEmail(@RequestBody FindEmailRequest request) {
        FindEmailResponse response = authFacade.findEmailByPhoneAndName(request);
        return ResponseEntity.ok(new CommonResponse<>("success", response, "이메일 찾기 성공"));
    }

    /**
     * 클라이언트 IP 추출
     */
    private String extractClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        return ip;
    }

    /**
     * 디바이스 정보 파싱
     */
    private String parseDeviceInfo(HttpServletRequest request) {
        String userAgent = request.getHeader("User-Agent");

        if (userAgent == null) return "Unknown";

        if (userAgent.contains("Windows")) return "Windows PC";
        if (userAgent.contains("Macintosh")) return "Mac";
        if (userAgent.contains("iPhone")) return "iPhone";
        if (userAgent.contains("Android")) return "Android";
        if (userAgent.contains("Linux")) return "Linux";

        return "기타 브라우저";
    }
}
