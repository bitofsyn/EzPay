package com.example.ezpay.e2e;

import com.example.ezpay.modules.demo.DemoAccounts;
import com.example.ezpay.repository.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 둘러보기는 기본값이 꺼짐이다. 꺼져 있으면 체험 계정을 만들지 않고 로그인도 거절한다. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:demo-disabled-e2e;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never",
        "ezpay.kafka.enabled=false"
})
@AutoConfigureMockMvc
class DemoLoginDisabledE2ETest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;

    @Test
    void rejectsDemoLoginWhenDisabled() throws Exception {
        mockMvc.perform(post("/users/demo/login"))
                .andExpect(status().isForbidden());
        assertThat(userRepository.findByEmail(DemoAccounts.VISITOR.email())).isEmpty();
    }
}
