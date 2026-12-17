package com.example.ezpay.e2e;

import com.example.ezpay.modules.demo.DemoAccounts;
import com.example.ezpay.modules.demo.DemoDataService;
import com.example.ezpay.modules.risk.repository.RiskTransactionRepository;
import com.example.ezpay.modules.systemlog.repository.SystemLogRepository;
import com.example.ezpay.repository.admin.AdminAlertRepository;
import com.example.ezpay.repository.user.AccountRepository;
import com.example.ezpay.repository.user.ErrorLogRepository;
import com.example.ezpay.repository.user.TrainingDataRepository;
import com.example.ezpay.repository.user.TransactionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 로그인 화면 "둘러보기"가 비밀번호 없이 체험 계정으로 들어오고, 함께 쓰는 체험 계정을 망가뜨리는
 * 작업은 막히며, 초기화하면 처음 상태로 돌아오는지 검증한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:demo-login-e2e;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never",
        "ezpay.kafka.enabled=false",
        "ezpay.demo.login-enabled=true",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.properties.mail.smtp.connectiontimeout=100",
        "spring.mail.properties.mail.smtp.timeout=100"
})
@AutoConfigureMockMvc
class DemoLoginFlowE2ETest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired DemoDataService demoDataService;
    @Autowired AccountRepository accountRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired SystemLogRepository systemLogRepository;
    @Autowired ErrorLogRepository errorLogRepository;
    @Autowired RiskTransactionRepository riskTransactionRepository;
    @Autowired AdminAlertRepository adminAlertRepository;
    @Autowired TrainingDataRepository trainingDataRepository;

    private long seededTransactionCount;

    @BeforeEach
    void resetDemoData() {
        demoDataService.reset();
        seededTransactionCount = transactionRepository.count();
    }

    @Test
    void entersDemoAccountWithoutPasswordAndShowsSeededHistory() throws Exception {
        MvcResult login = mockMvc.perform(post("/users/demo/login"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = read(login).path("data");
        assertThat(data.path("email").asText()).isEqualTo(DemoAccounts.VISITOR.email());
        assertThat(data.path("role").asText()).isEqualTo("USER");
        assertThat(data.path("csrfToken").asText()).isNotBlank();
        assertThat(login.getResponse().getCookie("refresh_token")).isNotNull();
        String token = data.path("token").asText();

        JsonNode accounts = read(mockMvc.perform(get("/account/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn()).path("data");
        assertThat(accounts).hasSize(2);
        assertThat(balanceOf(accounts, DemoAccounts.VISITOR_MAIN.accountNumber()))
                .isEqualTo(DemoAccounts.VISITOR_MAIN.balance().intValue());

        long mainId = accountId(DemoAccounts.VISITOR_MAIN.accountNumber());
        JsonNode history = read(mockMvc.perform(get("/transaction/account/{id}", mainId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn()).path("data");
        assertThat(history.size()).isGreaterThanOrEqualTo(30);

        // 저장 시각이 아니라 지난 석 달에 걸친 날짜로 보여야 한다.
        Instant oldest = transactionRepository.findAll().stream()
                .map(t -> t.getTransactionDate().toInstant())
                .min(Instant::compareTo)
                .orElseThrow();
        assertThat(Duration.between(oldest, Instant.now()).toDays()).isGreaterThanOrEqualTo(80);
    }

    @Test
    void sharedDemoAccountDoesNotShowVisitorIpToOtherVisitors() throws Exception {
        JsonNode demo = read(mockMvc.perform(post("/users/demo/login").header("X-Forwarded-For", "203.0.113.7"))
                .andReturn()).path("data");
        assertThat(loginTraces(demo)).contains("로그인 알림").doesNotContain("203.0.113.7");

        // 실회원은 본인만 보므로 접속 IP 를 그대로 확인할 수 있어야 한다.
        String email = "real-" + UUID.randomUUID() + "@ezpay.test";
        register(email);
        JsonNode real = read(mockMvc.perform(post("/users/login").header("X-Forwarded-For", "203.0.113.7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password1!"}
                                """.formatted(email)))
                .andReturn()).path("data");
        assertThat(loginTraces(real)).contains("203.0.113.7");
    }

    private String loginTraces(JsonNode login) throws Exception {
        String auth = bearer(login.path("token").asText());
        return read(mockMvc.perform(get("/user-notifications").header("Authorization", auth))
                .andExpect(status().isOk()).andReturn()).toString()
                + read(mockMvc.perform(get("/users/{id}/login-history", login.path("userId").asLong())
                .header("Authorization", auth)).andExpect(status().isOk()).andReturn());
    }

    @Test
    void demoAccountCannotSignInWithPasswordOrResetItsPassword() throws Exception {
        mockMvc.perform(post("/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password1!"}
                                """.formatted(DemoAccounts.VISITOR.email())))
                .andExpect(status().is4xxClientError());

        mockMvc.perform(post("/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s"}
                                """.formatted(DemoAccounts.VISITOR.email())))
                .andExpect(status().isOk());
    }

    @Test
    void blocksChangesThatWouldBreakTheSharedDemoAccount() throws Exception {
        JsonNode data = read(mockMvc.perform(post("/users/demo/login")).andReturn()).path("data");
        String token = data.path("token").asText();
        long userId = data.path("userId").asLong();

        mockMvc.perform(put("/users/{id}", userId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "바꾼 이름"}
                                """))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/users/{id}", userId).header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/account/{id}", accountId(DemoAccounts.VISITOR_SAVINGS.accountNumber()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsTransfersOnlyBetweenDemoAccounts() throws Exception {
        String demoToken = read(mockMvc.perform(post("/users/demo/login")).andReturn())
                .path("data").path("token").asText();
        long demoMain = accountId(DemoAccounts.VISITOR_MAIN.accountNumber());
        long friendMain = accountId(DemoAccounts.FRIEND_MAIN.accountNumber());

        mockMvc.perform(transfer(demoToken, demoMain, friendMain, "10000"))
                .andExpect(status().isAccepted());

        String email = "real-" + UUID.randomUUID() + "@ezpay.test";
        register(email);
        String realToken = login(email);
        long realAccount = createAccount(realToken, "50000");

        mockMvc.perform(transfer(demoToken, demoMain, realAccount, "10000"))
                .andExpect(status().isForbidden());
        mockMvc.perform(transfer(realToken, realAccount, friendMain, "10000"))
                .andExpect(status().isForbidden());
    }

    @Test
    void demoActivityLeavesNothingInAdminData() throws Exception {
        long systemLogs = systemLogRepository.count();
        long errorLogs = errorLogRepository.count();
        long risks = riskTransactionRepository.count();
        long alerts = adminAlertRepository.count();
        long training = trainingDataRepository.count();

        String token = read(mockMvc.perform(post("/users/demo/login")).andReturn())
                .path("data").path("token").asText();
        long demoMain = accountId(DemoAccounts.VISITOR_MAIN.accountNumber());
        long friendMain = accountId(DemoAccounts.FRIEND_MAIN.accountNumber());
        // 성공 송금(카테고리 직접 수정 → 원래는 AI 학습 데이터로 저장)과 1회 한도(10만원) 초과로 실패하는 송금
        mockMvc.perform(transfer(token, demoMain, friendMain, "10000", true)).andExpect(status().isAccepted());
        mockMvc.perform(transfer(token, demoMain, friendMain, "200000", false));

        assertThat(systemLogRepository.count()).isEqualTo(systemLogs);
        assertThat(errorLogRepository.count()).isEqualTo(errorLogs);
        assertThat(riskTransactionRepository.count()).isEqualTo(risks);
        assertThat(adminAlertRepository.count()).isEqualTo(alerts);
        assertThat(trainingDataRepository.count()).isEqualTo(training);

        // 실회원 송금은 그대로 관리자 시스템 로그와 학습 데이터에 남는다.
        String email = "real-" + UUID.randomUUID() + "@ezpay.test";
        register(email);
        String realToken = login(email);
        long realFrom = createAccount(realToken, "50000");
        long realTo = createAccount(realToken, "0");
        long logsBeforeReal = systemLogRepository.count();
        mockMvc.perform(transfer(realToken, realFrom, realTo, "10000", true)).andExpect(status().isAccepted());
        assertThat(systemLogRepository.count()).isGreaterThan(logsBeforeReal);
        assertThat(trainingDataRepository.count()).isEqualTo(training + 1);
    }

    @Test
    void resetRestoresBalancesHistoryAndRemovesVisitorAccounts() throws Exception {
        String token = read(mockMvc.perform(post("/users/demo/login")).andReturn())
                .path("data").path("token").asText();
        long demoMain = accountId(DemoAccounts.VISITOR_MAIN.accountNumber());
        long friendMain = accountId(DemoAccounts.FRIEND_MAIN.accountNumber());
        mockMvc.perform(transfer(token, demoMain, friendMain, "50000")).andExpect(status().isAccepted());
        createAccount(token, "777");

        demoDataService.reset();

        JsonNode accounts = read(mockMvc.perform(get("/account/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn()).path("data");
        assertThat(accounts).hasSize(2);
        assertThat(balanceOf(accounts, DemoAccounts.VISITOR_MAIN.accountNumber()))
                .isEqualTo(DemoAccounts.VISITOR_MAIN.balance().intValue());
        assertThat(transactionRepository.count()).isEqualTo(seededTransactionCount);
    }

    private long accountId(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber).orElseThrow().getAccountId();
    }

    private static int balanceOf(JsonNode accounts, String accountNumber) {
        for (JsonNode account : accounts) {
            if (accountNumber.equals(account.path("accountNumber").asText())) {
                return account.path("balance").decimalValue().intValue();
            }
        }
        throw new AssertionError("계좌가 없습니다: " + accountNumber);
    }

    private RequestBuilder transfer(String token, long from, long to, String amount) {
        return transfer(token, from, to, amount, false);
    }

    private RequestBuilder transfer(String token, long from, long to, String amount, boolean categoryEdited) {
        return post("/transaction/transfer")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": %d, "toAccountId": %d, "amount": %s, "memo": "체험 송금", "category": "식비",
                         "categoryManuallyEdited": %s}
                        """.formatted(from, to, amount, categoryEdited));
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/users/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password1!", "name": "실회원", "phoneNumber": "010-8888-8888"}
                                """.formatted(email)))
                .andExpect(status().isCreated());
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password1!"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        return read(result).path("data").path("token").asText();
    }

    private long createAccount(String token, String balance) throws Exception {
        MvcResult result = mockMvc.perform(post("/account")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bankName": "EzPay", "balance": %s}
                                """.formatted(balance)))
                .andExpect(status().isOk())
                .andReturn();
        return read(result).path("data").path("accountId").asLong();
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
