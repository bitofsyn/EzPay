package com.example.ezpay.e2e;

import com.example.ezpay.model.user.Accounts;
import com.example.ezpay.model.user.Transaction;
import com.example.ezpay.model.user.User;
import com.example.ezpay.modules.admin.api.dto.DailyTransactionStats;
import com.example.ezpay.modules.admin.api.dto.DashboardMetricsInfo;
import com.example.ezpay.modules.admin.api.dto.RecentActivityLog;
import com.example.ezpay.modules.admin.internal.service.AdminService;
import com.example.ezpay.modules.demo.DemoAccounts;
import com.example.ezpay.modules.demo.DemoDataService;
import com.example.ezpay.modules.systemlog.entity.LogLevel;
import com.example.ezpay.modules.systemlog.entity.SystemLog;
import com.example.ezpay.modules.systemlog.service.SystemLogService;
import com.example.ezpay.repository.user.AccountRepository;
import com.example.ezpay.repository.user.TransactionRepository;
import com.example.ezpay.repository.user.UserRepository;
import com.example.ezpay.shared.common.enums.AuthProvider;
import com.example.ezpay.shared.common.enums.Role;
import com.example.ezpay.shared.common.enums.Status;
import com.example.ezpay.shared.common.enums.TransactionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 관리자 대시보드 통계(사용자·계좌·거래 수, TPS·성공률, 추이, 최근 활동, 거래 로그), 사용자 관리 목록,
 * 거래 관리 목록에서 둘러보기 체험 계정과 그 거래가 빠지는지 검증한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:admin-dashboard-demo-e2e;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never",
        "ezpay.kafka.enabled=false",
        "ezpay.demo.login-enabled=true",
        "spring.mail.host=localhost",
        "spring.mail.port=1"
})
class AdminDashboardExcludesDemoE2ETest {

    @Autowired AdminService adminService;
    @Autowired SystemLogService systemLogService;
    @Autowired DemoDataService demoDataService;
    @Autowired UserRepository userRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired TransactionRepository transactionRepository;

    private long demoTransactionCount;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.findAll().stream()
                .filter(u -> !DemoAccounts.isDemoEmail(u.getEmail()))
                .forEach(userRepository::delete);
        demoDataService.reset();
        demoTransactionCount = transactionRepository.count();

        Accounts sender = account(user("real-sender@example.com", "실회원 보내는이"), "7000000001");
        Accounts receiver = account(user("real-receiver@example.com", "실회원 받는이"), "7000000002");
        transactionRepository.save(Transaction.builder()
                .requestId("real-" + UUID.randomUUID())
                .senderAccount(sender)
                .receiverAccount(receiver)
                .amount(new BigDecimal("5000"))
                .status(TransactionStatus.SUCCESS)
                .description("송금 완료")
                .build());
    }

    @Test
    void dashboardMetricsCountOnlyRealUsersAccountsAndTransactions() {
        assertThat(demoTransactionCount).isGreaterThanOrEqualTo(30);

        DashboardMetricsInfo metrics = adminService.getDashboardMetrics();

        assertThat(metrics.getTotalUsers()).isEqualTo(2);
        assertThat(metrics.getActiveUsers()).isEqualTo(2);
        assertThat(metrics.getTotalAccounts()).isEqualTo(2);
        assertThat(metrics.getTotalTransactions()).isEqualTo(1);
        assertThat(metrics.getTotalVolume()).isEqualByComparingTo("5000");
        assertThat(metrics.getDailyTransactionCount()).isEqualTo(1);

        assertThat(adminService.getDashboardStats().getTotalTransactions()).isEqualTo(1);
    }

    @Test
    void trendsActivitiesAndDashboardLogLeaveOutDemoTransactions() {
        long weeklyCount = adminService.getWeeklyTransactionTrend().stream()
                .mapToLong(DailyTransactionStats::getTransactionCount).sum();
        assertThat(weeklyCount).isEqualTo(1);

        long hourlyCount = adminService.getTodayHourlyTransactions().stream()
                .mapToLong(h -> h.getTransactionCount()).sum();
        assertThat(hourlyCount).isEqualTo(1);

        assertThat(adminService.getRecentActivities(20)).filteredOn(a -> "transaction".equals(a.getType()))
                .extracting(RecentActivityLog::getUserName)
                .containsExactly("실회원 보내는이");

        // 대시보드 거래 로그와 거래 관리 화면이 쓰는 전체 조회에도 체험 거래는 없다.
        assertThat(adminService.getAllTransactions()).hasSize(1);
        assertThat(transactionRepository.count()).isEqualTo(demoTransactionCount + 1);
    }

    @Test
    void userManagementListShowsOnlyRealUsers() {
        assertThat(adminService.getAllUsers())
                .extracting(u -> u.getEmail())
                .containsExactlyInAnyOrder("real-sender@example.com", "real-receiver@example.com");
    }

    @Test
    void transferLimitsAndSystemLogsLeaveOutDemoAccounts() {
        assertThat(adminService.getAllTransferLimits())
                .extracting(l -> l.getUserId())
                .doesNotContainAnyElementsOf(userRepository.findAll().stream()
                        .filter(u -> DemoAccounts.isDemoEmail(u.getEmail()))
                        .map(User::getUserId).toList());

        // 예전 버전이 남긴 둘러보기 로그인 기록은 관리자 시스템 로그 조회에서 빠진다.
        systemLogService.save(SystemLog.builder().logTime(LocalDateTime.now()).level(LogLevel.INFO)
                .service("AuthService").message("둘러보기 로그인: " + DemoAccounts.VISITOR.email()).build());
        systemLogService.save(SystemLog.builder().logTime(LocalDateTime.now()).level(LogLevel.INFO)
                .service("AuthService").message("로그인 성공: real-sender@example.com").build());
        assertThat(systemLogService.getRecentLogs(50))
                .extracting(l -> l.getMessage())
                .contains("로그인 성공: real-sender@example.com")
                .noneMatch(m -> m.contains(DemoAccounts.EMAIL_DOMAIN));
    }

    private User user(String email, String name) {
        return userRepository.save(User.builder()
                .email(email)
                .password("{noop}unused")
                .name(name)
                .phoneNumber("010-1234-5678")
                .status(Status.ACTIVE)
                .role(Role.USER)
                .authProvider(AuthProvider.LOCAL)
                .build());
    }

    private Accounts account(User owner, String number) {
        return accountRepository.save(Accounts.builder()
                .user(owner)
                .accountNumber(number)
                .bankName("테스트은행")
                .isMain(true)
                .balance(new BigDecimal("100000"))
                .build());
    }
}
