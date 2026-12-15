package com.example.ezpay.modules.demo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 둘러보기가 켜져 있으면 기동할 때와 매일 정해진 시각(기본 04:00 KST)에 체험 데이터를 초기화한다.
 * 무료 인스턴스는 잠들었다 깨어날 때마다 다시 기동하므로, 그때도 깨끗한 상태로 시작한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(DemoProperties.class)
public class DemoDataScheduler implements ApplicationRunner {

    private final DemoProperties properties;
    private final DemoDataService demoDataService;

    @Override
    public void run(ApplicationArguments args) {
        resetIfEnabled();
    }

    @Scheduled(cron = "${ezpay.demo.reset-cron:0 0 4 * * *}", zone = "Asia/Seoul")
    public void scheduledReset() {
        resetIfEnabled();
    }

    private void resetIfEnabled() {
        if (!properties.loginEnabled()) {
            return;
        }
        try {
            demoDataService.reset();
        } catch (RuntimeException e) {
            // 체험 데이터 문제로 서비스 기동이 막히면 안 된다. 다음 초기화 때 다시 시도한다.
            log.error("[DEMO] 체험 데이터 초기화 실패", e);
        }
    }
}
