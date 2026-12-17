package com.example.ezpay.shared.security;

import com.example.ezpay.model.user.User;
import com.example.ezpay.repository.user.UserRepository;
import com.example.ezpay.shared.common.enums.Role;
import com.example.ezpay.shared.common.enums.Status;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 액세스 토큰은 URL 로 받지 않는다. 주소는 프록시·접속 로그·브라우저 기록에 남아 토큰이 유출될 수 있다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:query-token-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never",
        "ezpay.kafka.enabled=false"
})
@AutoConfigureMockMvc
class QueryTokenRejectionIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired UserRepository userRepository;

    @Test
    void tokenInQueryStringDoesNotAuthenticateAnyApi() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        mockMvc.perform(get("/users/me").param("token", tokenFor(Role.USER)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/dashboard/metrics").param("token", admin))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/stream/tps-metrics").param("token", admin))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/user-notifications/stream").param("token", admin))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void streamsAcceptTokenInAuthorizationHeader() throws Exception {
        mockMvc.perform(get("/user-notifications/stream").header("Authorization", "Bearer " + tokenFor(Role.USER)))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted());
        mockMvc.perform(get("/admin/stream/tps-metrics").header("Authorization", "Bearer " + tokenFor(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted());
    }

    private String tokenFor(Role role) {
        return jwtUtil.generateToken(userRepository.save(User.builder()
                .email(role.name().toLowerCase() + "-" + UUID.randomUUID() + "@ezpay.test")
                .password("unused")
                .name("토큰 테스트")
                .phoneNumber("010-0000-0000")
                .status(Status.ACTIVE)
                .role(role)
                .build()));
    }
}
