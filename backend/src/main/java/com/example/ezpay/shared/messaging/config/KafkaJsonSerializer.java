package com.example.ezpay.shared.messaging.config;

import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kafka 메시지를 Spring Boot 3(Jackson 2) 때와 같은 JSON 으로 쓴다.
 *
 * <p>Jackson 3 은 기본값이 여럿 바뀌었다(시각을 ISO 문자열로 쓰기 등). 이미 토픽과 DLT 에 쌓인 메시지,
 * 배포 중 함께 떠 있는 이전 버전과 형식이 어긋나지 않도록 Jackson 2 기본값을 유지한다.
 * 형식은 KafkaMessageFormatTest 가 고정한다.
 */
public class KafkaJsonSerializer extends JacksonJsonSerializer<Object> {

    public KafkaJsonSerializer() {
        super(jackson2CompatibleMapper());
    }

    static JsonMapper jackson2CompatibleMapper() {
        return JacksonMapperUtils.enhancedJsonMapper().rebuild()
                .configureForJackson2()
                // configureForJackson2 가 되돌린 spring-kafka 기본 설정을 다시 적용한다(모르는 필드는 무시).
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(MapperFeature.DEFAULT_VIEW_INCLUSION)
                .build();
    }
}
