package com.example.ezpay.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * API 응답·요청 JSON 형식이 Spring Boot 3(Jackson 2) 때와 같은지 확인한다.
 * 기대값은 업그레이드 전 빌드가 실제로 내보낸 값이다. 프런트엔드가 이 형식으로 날짜와 금액을 읽는다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:api-json-format;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=never",
        "ezpay.kafka.enabled=false"
})
class ApiJsonFormatTest {

    @Autowired ObjectMapper objectMapper;

    public static class Sample {
        // 서버 시간대와 무관하게 같은 순간을 가리키도록 Instant 로 만든다(CI 는 UTC, 응답은 Asia/Seoul 로 쓴다).
        public Timestamp ts = Timestamp.from(Instant.parse("2026-12-29T00:05:07.123Z"));
        public Instant instant = Instant.parse("2026-12-29T00:05:07.123456Z");
        public LocalDate date = LocalDate.of(2026, 12, 29);
        public LocalDateTime ldt = LocalDateTime.of(2026, 12, 29, 9, 5, 7, 123456789);
        public LocalDateTime ldtNoFraction = LocalDateTime.of(2026, 12, 29, 9, 5, 7);
        public Duration duration = Duration.ofSeconds(90);
        public BigDecimal money = new BigDecimal("1000.50");
        public BigDecimal bigScale = new BigDecimal("1E+3");
        public byte[] bytes = {1, 2, 3};
        public String nothing = null;
        public long primitive = 5;
        public DayOfWeek enumValue = DayOfWeek.MONDAY;
        public Map<String, Object> map = Map.of("b", 1);
        public Optional<String> opt = Optional.of("x");
        private final boolean main = true;
        public double dbl = 1.0;
        public float ratio = 0.1f;

        public boolean isMain() {
            return main;
        }
    }

    @Test
    void writesTheSameJsonAsBeforeTheUpgrade() {
        String expected = "{\"ts\":\"2026-12-29T09:05:07.123+09:00\",\"instant\":\"2026-12-29T00:05:07.123456Z\","
                + "\"date\":\"2026-12-29\",\"ldt\":\"2026-12-29T09:05:07.123456789\",\"ldtNoFraction\":\"2026-12-29T09:05:07\","
                + "\"duration\":\"PT1M30S\",\"money\":1000.50,\"bigScale\":1E+3,\"bytes\":\"AQID\",\"nothing\":null,"
                + "\"primitive\":5,\"enumValue\":\"MONDAY\",\"map\":{\"b\":1},\"opt\":\"x\",\"main\":true,\"dbl\":1.0,\"ratio\":0.1}";

        assertThat(objectMapper.writeValueAsString(new Sample())).isEqualTo(expected);
    }

    /** 모르는 필드는 무시하고, 값이 null 인 기본형 필드는 기본값으로 채운다. Jackson 3 기본 설정으로는 400 이 된다. */
    @Test
    void readsRequestsWithTheSameLeniencyAsBefore() {
        Sample read = objectMapper.readValue(
                "{\"ldt\":\"2026-12-29T09:05:07\",\"unknown\":1,\"primitive\":null,\"money\":\"12.5\",\"enumValue\":\"MONDAY\"}",
                Sample.class);

        assertThat(read.ldt).isEqualTo(LocalDateTime.of(2026, 12, 29, 9, 5, 7));
        assertThat(read.primitive).isZero();
        assertThat(read.money).isEqualByComparingTo("12.5");
    }

    @Test
    void ignoresTrailingContentAfterTheJsonValue() {
        assertThat(objectMapper.readValue("{\"a\":1} trailing", Map.class)).containsEntry("a", 1);
    }
}
