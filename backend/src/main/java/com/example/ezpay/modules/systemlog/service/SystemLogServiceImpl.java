package com.example.ezpay.modules.systemlog.service;

import com.example.ezpay.modules.demo.DemoAccounts;
import com.example.ezpay.modules.realtime.EventBroadcaster;
import com.example.ezpay.modules.systemlog.dto.SystemLogInfo;
import com.example.ezpay.modules.systemlog.entity.SystemLog;
import com.example.ezpay.modules.systemlog.repository.SystemLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SystemLogServiceImpl implements SystemLogService {

    private static final String SSE_CHANNEL_SYSTEM_LOGS = "system-logs";

    private final SystemLogRepository systemLogRepository;
    private final EventBroadcaster eventBroadcaster;

    @Override
    @Transactional(readOnly = true)
    public List<SystemLogInfo> getRecentLogs(int limit) {
        int size = limit > 0 ? limit : 30;
        // 예전에 남은 둘러보기 로그인 기록 등 체험 계정이 적힌 로그는 관리자 화면에 내보내지 않는다.
        return systemLogRepository.findByMessageNotContainingOrderByLogTimeDesc(
                        DemoAccounts.EMAIL_DOMAIN, PageRequest.of(0, size)).stream()
                .map(SystemLogInfo::from)
                .toList();
    }

    @Override
    // 별도 트랜잭션: 호출측(송금)이 롤백돼도 로그는 남고, 로그 저장 실패가 송금을 오염시키지 않는다.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public SystemLog save(SystemLog systemLog) {
        SystemLog saved = systemLogRepository.save(systemLog);
        eventBroadcaster.broadcastToSse(SSE_CHANNEL_SYSTEM_LOGS, SystemLogInfo.from(saved));
        return saved;
    }
}
