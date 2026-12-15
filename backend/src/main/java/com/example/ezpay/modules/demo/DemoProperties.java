package com.example.ezpay.modules.demo;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 로그인 화면 "둘러보기" 설정. 기본값은 꺼짐이며, 켜면 비밀번호 없이 체험 계정 세션을 발급한다.
 * 관리자 화면 둘러보기는 실제 가입자 정보가 보이므로 제공하지 않는다.
 */
@ConfigurationProperties(prefix = "ezpay.demo")
public record DemoProperties(boolean loginEnabled) {
}
