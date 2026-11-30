package com.example.ezpay.modules.auth.api.dto;

public record RefreshSession(String refreshToken, String csrfToken, LoginResponse loginResponse) {
}
