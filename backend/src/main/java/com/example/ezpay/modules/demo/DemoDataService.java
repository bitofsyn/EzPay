package com.example.ezpay.modules.demo;

import com.example.ezpay.model.user.Accounts;
import com.example.ezpay.model.user.Notification;
import com.example.ezpay.model.user.Transaction;
import com.example.ezpay.model.user.TransferLimit;
import com.example.ezpay.model.user.User;
import com.example.ezpay.modules.demo.DemoAccounts.DemoAccount;
import com.example.ezpay.modules.demo.DemoAccounts.DemoUser;
import com.example.ezpay.repository.user.AccountRepository;
import com.example.ezpay.repository.user.NotificationRepository;
import com.example.ezpay.repository.user.TransactionRepository;
import com.example.ezpay.repository.user.TransferLimitRepository;
import com.example.ezpay.repository.user.UserRepository;
import com.example.ezpay.shared.common.enums.AuthProvider;
import com.example.ezpay.shared.common.enums.NotificationType;
import com.example.ezpay.shared.common.enums.Role;
import com.example.ezpay.shared.common.enums.Status;
import com.example.ezpay.shared.common.enums.TransactionStatus;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.example.ezpay.modules.demo.DemoAccounts.EMPLOYER_MAIN;
import static com.example.ezpay.modules.demo.DemoAccounts.FRIEND_MAIN;
import static com.example.ezpay.modules.demo.DemoAccounts.LANDLORD_MAIN;
import static com.example.ezpay.modules.demo.DemoAccounts.VISITOR_MAIN;
import static com.example.ezpay.modules.demo.DemoAccounts.VISITOR_SAVINGS;

/**
 * 체험 계정·계좌·거래 내역을 처음 상태로 되돌린다. 여러 방문자가 같은 체험 계정을 함께 쓰므로,
 * 누군가 잔액을 다 쓰거나 계좌를 늘려도 다음 초기화 때 원래 모습으로 돌아온다.
 *
 * 체험 계정끼리 오간 거래만 지운다. 실제 회원과의 송금은 {@link DemoGuard}가 막지만, 혹시 남아 있으면
 * 그 거래와 계좌는 건드리지 않는다(실제 회원의 내역을 지우지 않기 위해).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DemoDataService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final BigDecimal DAILY_LIMIT = new BigDecimal("1000000.00");
    private static final BigDecimal PER_TRANSACTION_LIMIT = new BigDecimal("100000.00");

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final TransferLimitRepository transferLimitRepository;
    private final NotificationRepository notificationRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final EntityManager entityManager;

    @Transactional
    public void reset() {
        ensureUsersAndAccounts();
        entityManager.flush();

        List<Long> userIds = userIds();
        List<Long> accountIds = entityManager.createQuery(
                        "select a.accountId from Accounts a where a.user.userId in :userIds", Long.class)
                .setParameter("userIds", userIds)
                .getResultList();

        int deletedTransactions = entityManager.createQuery(
                        "delete from Transaction t where t.senderAccount.accountId in :ids"
                                + " and t.receiverAccount.accountId in :ids")
                .setParameter("ids", accountIds)
                .executeUpdate();
        // 방문자가 새로 만든 계좌는 지우되, 실제 회원과의 거래가 남은 계좌는 둔다.
        entityManager.createQuery(
                        "delete from Accounts a where a.user.userId in :userIds"
                                + " and a.accountNumber not in :seedNumbers"
                                + " and not exists (select t.transactionId from Transaction t"
                                + " where t.senderAccount = a or t.receiverAccount = a)")
                .setParameter("userIds", userIds)
                .setParameter("seedNumbers", DemoAccounts.accountNumbers())
                .executeUpdate();
        for (String entity : List.of("UserNotification", "LoginHistory", "TransactionFilter")) {
            entityManager.createQuery("delete from " + entity + " e where e.user.userId in :userIds")
                    .setParameter("userIds", userIds)
                    .executeUpdate();
        }
        entityManager.clear();

        restoreUsersAndLimits();
        Map<String, Accounts> accounts = restoreAccounts();
        int seeded = seedTransactions(accounts);
        log.info("[DEMO] 체험 데이터 초기화 완료: 거래 {}건 삭제, {}건 생성", deletedTransactions, seeded);
    }

    private void ensureUsersAndAccounts() {
        Map<String, User> users = new HashMap<>();
        for (DemoUser demoUser : DemoAccounts.USERS) {
            User user = userRepository.findByEmail(demoUser.email()).orElseGet(() -> createUser(demoUser));
            users.put(demoUser.email(), user);
        }
        for (DemoAccount demoAccount : DemoAccounts.ACCOUNTS) {
            if (accountRepository.findByAccountNumber(demoAccount.accountNumber()).isEmpty()) {
                accountRepository.save(Accounts.builder()
                        .user(users.get(demoAccount.owner().email()))
                        .accountNumber(demoAccount.accountNumber())
                        .bankName(demoAccount.bankName())
                        .isMain(demoAccount.main())
                        .balance(demoAccount.balance())
                        .build());
            }
        }
    }

    private User createUser(DemoUser demoUser) {
        // 아무도 모르는 비밀번호라 일반 로그인으로는 들어올 수 없다. 둘러보기(/users/demo/login)로만 들어온다.
        User user = userRepository.save(User.builder()
                .email(demoUser.email())
                .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                .name(demoUser.name())
                .phoneNumber(demoUser.phoneNumber())
                .status(Status.ACTIVE)
                .role(Role.USER)
                .authProvider(AuthProvider.LOCAL)
                .build());
        notificationRepository.saveAll(List.of(
                Notification.builder().user(user).notificationType(NotificationType.EMAIL).isEnabled(false).build(),
                Notification.builder().user(user).notificationType(NotificationType.PUSH).isEnabled(true).build()));
        log.info("[DEMO] 체험 계정 생성: {}", demoUser.email());
        return user;
    }

    private List<Long> userIds() {
        return DemoAccounts.USERS.stream()
                .map(demoUser -> userRepository.findByEmail(demoUser.email()).orElseThrow().getUserId())
                .toList();
    }

    private void restoreUsersAndLimits() {
        for (DemoUser demoUser : DemoAccounts.USERS) {
            User user = userRepository.findByEmail(demoUser.email()).orElseThrow();
            user.setName(demoUser.name());
            user.setPhoneNumber(demoUser.phoneNumber());
            user.setStatus(Status.ACTIVE);
            user.setRole(Role.USER);
            TransferLimit limit = transferLimitRepository.findByUserId(user.getUserId())
                    .orElseGet(() -> TransferLimit.builder().user(user).build());
            limit.setDailyLimit(DAILY_LIMIT);
            limit.setPerTransactionLimit(PER_TRANSACTION_LIMIT);
            transferLimitRepository.save(limit);
        }
    }

    private Map<String, Accounts> restoreAccounts() {
        Map<String, Accounts> accounts = new HashMap<>();
        for (DemoAccount demoAccount : DemoAccounts.ACCOUNTS) {
            Accounts account = accountRepository.findByAccountNumber(demoAccount.accountNumber()).orElseThrow();
            account.setBankName(demoAccount.bankName());
            account.setMain(demoAccount.main());
            account.setBalance(demoAccount.balance());
            accounts.put(demoAccount.accountNumber(), account);
        }
        return accounts;
    }

    private int seedTransactions(Map<String, Accounts> accounts) {
        ZonedDateTime now = ZonedDateTime.now(SEOUL);
        List<Seed> plan = plan();
        List<Transaction> saved = new ArrayList<>();
        for (Seed seed : plan) {
            saved.add(transactionRepository.save(Transaction.builder()
                    .requestId("demo-" + UUID.randomUUID())
                    .senderAccount(accounts.get(seed.from().accountNumber()))
                    .receiverAccount(accounts.get(seed.to().accountNumber()))
                    .amount(new BigDecimal(seed.amount()))
                    .status(TransactionStatus.SUCCESS)
                    .description("송금 완료")
                    .category(seed.category())
                    .memo(seed.memo())
                    .build()));
        }
        entityManager.flush();
        // transactionDate는 @CreationTimestamp라 저장 시각으로 채워진다. 지난 내역처럼 보이게 날짜를 되돌린다.
        for (int i = 0; i < plan.size(); i++) {
            Seed seed = plan.get(i);
            ZonedDateTime at = now.minusDays(seed.daysAgo()).withHour(seed.hour()).withMinute(seed.minute())
                    .withSecond(0).withNano(0);
            if (at.isAfter(now)) {
                at = now.minusMinutes(plan.size() - i);
            }
            entityManager.createQuery("update Transaction t set t.transactionDate = :at where t.transactionId = :id")
                    .setParameter("at", Timestamp.from(at.toInstant()))
                    .setParameter("id", saved.get(i).getTransactionId())
                    .executeUpdate();
        }
        return plan.size();
    }

    /** 최근 석 달치 체험 거래. 급여·월세·관리비가 매달 반복되고, 친구와의 소액 정산이 섞여 있다. */
    private static List<Seed> plan() {
        List<Seed> plan = new ArrayList<>();
        for (int month = 0; month < 3; month++) {
            int offset = month * 30;
            plan.add(new Seed(offset + 15, 9, 10, EMPLOYER_MAIN, VISITOR_MAIN, "2800000", "수입", "급여"));
            plan.add(new Seed(offset + 14, 8, 30, VISITOR_MAIN, LANDLORD_MAIN, "550000", "주거", "월세"));
            plan.add(new Seed(offset + 12, 21, 0, VISITOR_MAIN, VISITOR_SAVINGS, "200000", "투자/저축", "비상금 모으기"));
            plan.add(new Seed(offset + 6, 10, 0, VISITOR_MAIN, LANDLORD_MAIN, "120000", "공과금/통신", "관리비"));
        }
        plan.add(new Seed(1, 12, 40, VISITOR_MAIN, FRIEND_MAIN, "12000", "식비", "점심 더치페이"));
        plan.add(new Seed(2, 15, 20, VISITOR_MAIN, FRIEND_MAIN, "4800", "카페/간식", "커피 정산"));
        plan.add(new Seed(3, 23, 10, VISITOR_MAIN, FRIEND_MAIN, "18400", "교통", "택시비 정산"));
        plan.add(new Seed(5, 19, 30, VISITOR_MAIN, FRIEND_MAIN, "32000", "식비", "저녁 정산"));
        plan.add(new Seed(8, 18, 5, FRIEND_MAIN, VISITOR_MAIN, "25000", "문화/여가", "영화표 돌려받음"));
        plan.add(new Seed(9, 13, 0, VISITOR_MAIN, FRIEND_MAIN, "6500", "카페/간식", "디저트"));
        plan.add(new Seed(11, 20, 15, VISITOR_MAIN, FRIEND_MAIN, "45000", "쇼핑", "생일선물 공동구매"));
        plan.add(new Seed(17, 7, 50, VISITOR_MAIN, FRIEND_MAIN, "59800", "교통", "KTX 왕복 정산"));
        plan.add(new Seed(20, 12, 30, VISITOR_MAIN, FRIEND_MAIN, "15500", "식비", "점심 더치페이"));
        plan.add(new Seed(24, 21, 40, VISITOR_MAIN, FRIEND_MAIN, "38000", "문화/여가", "공연 티켓"));
        plan.add(new Seed(27, 19, 0, FRIEND_MAIN, VISITOR_MAIN, "12000", "식비", "지난번 밥값"));
        plan.add(new Seed(33, 11, 20, VISITOR_MAIN, FRIEND_MAIN, "21000", "식비", "브런치"));
        plan.add(new Seed(38, 16, 0, VISITOR_MAIN, FRIEND_MAIN, "4500", "카페/간식", "커피 정산"));
        plan.add(new Seed(41, 9, 30, VISITOR_MAIN, FRIEND_MAIN, "27000", "교통", "주유비 정산"));
        plan.add(new Seed(47, 14, 10, VISITOR_MAIN, FRIEND_MAIN, "64000", "쇼핑", "캠핑용품"));
        plan.add(new Seed(52, 12, 50, VISITOR_MAIN, FRIEND_MAIN, "16000", "식비", "점심 더치페이"));
        plan.add(new Seed(58, 15, 30, VISITOR_MAIN, FRIEND_MAIN, "9000", "카페/간식", "디저트"));
        plan.add(new Seed(63, 20, 0, VISITOR_MAIN, FRIEND_MAIN, "30000", "문화/여가", "보드게임 카페"));
        plan.add(new Seed(68, 19, 20, VISITOR_MAIN, FRIEND_MAIN, "19800", "식비", "저녁 정산"));
        plan.add(new Seed(75, 17, 0, VISITOR_MAIN, FRIEND_MAIN, "50000", "이체/송금", "축의금 대신 전달"));
        plan.add(new Seed(85, 22, 30, VISITOR_MAIN, FRIEND_MAIN, "14000", "교통", "택시비 정산"));
        return plan;
    }

    private record Seed(int daysAgo, int hour, int minute, DemoAccount from, DemoAccount to,
                        String amount, String category, String memo) {
    }
}
