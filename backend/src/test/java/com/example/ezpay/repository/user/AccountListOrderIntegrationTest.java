package com.example.ezpay.repository.user;

import com.example.ezpay.model.user.Accounts;
import com.example.ezpay.model.user.User;
import com.example.ezpay.shared.common.enums.Status;
import com.example.ezpay.shared.config.JpaConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 계좌 목록은 대표 계좌가 먼저, 나머지는 만든 순서로 나와야 한다.
 * 정렬 기준이 없으면 DB 가 돌려주는 순서를 그대로 쓰게 되어, PostgreSQL 에서는 송금으로 잔액이 바뀐 계좌가 뒤로 밀린다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:account-order-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never"
})
@Import(JpaConfig.class)
class AccountListOrderIntegrationTest {

    @Autowired AccountRepository accountRepository;
    @Autowired UserRepository userRepository;
    @Autowired EntityManager entityManager;

    @Test
    void listsMainAccountFirstThenInCreationOrder() {
        User user = userRepository.save(User.builder()
                .email("order-test@example.com")
                .password("password")
                .name("order-test")
                .status(Status.ACTIVE)
                .build());
        Accounts first = save(user, "ORDER-001", false);
        Accounts main = save(user, "ORDER-002", true);
        Accounts third = save(user, "ORDER-003", false);
        entityManager.flush();
        entityManager.clear();

        List<Accounts> byUserId = accountRepository.findByUserUserId(user.getUserId());
        List<Accounts> byUser = accountRepository.findByUser(user);

        assertThat(byUserId).extracting(Accounts::getAccountId)
                .containsExactly(main.getAccountId(), first.getAccountId(), third.getAccountId());
        assertThat(byUser).extracting(Accounts::getAccountId)
                .containsExactly(main.getAccountId(), first.getAccountId(), third.getAccountId());
        // 화면이 소유자 이름을 읽으므로 정렬을 넣어도 소유자를 함께 조회해야 한다.
        assertThat(entityManager.getEntityManagerFactory().getPersistenceUnitUtil()
                .isLoaded(byUserId.get(0), "user")).isTrue();
    }

    private Accounts save(User user, String accountNumber, boolean isMain) {
        return accountRepository.save(Accounts.builder()
                .user(user)
                .accountNumber(accountNumber)
                .bankName("EzPay")
                .isMain(isMain)
                .balance(new BigDecimal("1000"))
                .build());
    }
}
