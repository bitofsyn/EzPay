package com.example.ezpay.modules.systemlog.repository;

import com.example.ezpay.modules.systemlog.entity.SystemLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SystemLogRepository extends JpaRepository<SystemLog, Long> {

    List<SystemLog> findAllByOrderByLogTimeDesc(Pageable pageable);

    // 관리자 화면용: 메시지에 해당 문자열(둘러보기 체험 계정 도메인)이 들어간 로그는 뺀다.
    List<SystemLog> findByMessageNotContainingOrderByLogTimeDesc(String text, Pageable pageable);
}
