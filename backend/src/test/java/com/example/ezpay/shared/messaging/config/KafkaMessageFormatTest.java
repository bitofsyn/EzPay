package com.example.ezpay.shared.messaging.config;

import com.example.ezpay.shared.messaging.events.RealtimeTransactionEvent;
import com.example.ezpay.shared.messaging.events.RiskDetectionEvent;
import com.example.ezpay.shared.messaging.events.SystemLogEvent;
import com.example.ezpay.shared.messaging.events.TransferEvent;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Kafka 메시지 형식이 Spring Boot 3(Jackson 2) 때와 같은지 확인한다.
 * 기대값은 업그레이드 전 빌드가 실제로 내보낸 메시지다. 배포 직후에는 예전 형식 메시지가 토픽과 DLT 에 남아 있다.
 */
class KafkaMessageFormatTest {

    private static final LocalDateTime TIME = LocalDateTime.of(2026, 12, 29, 9, 5, 7, 123456789);
    private static final String TYPE_HEADER = "__TypeId__";

    @Test
    void transferEventKeepsFieldNamesAndTypeHeader() {
        Written written = write(new TransferEvent("req-1", 1L, 2L, new BigDecimal("1000.50"), "memo", "FOOD", true));

        assertSameJson(written.json, "{\"requestId\":\"req-1\",\"fromAccountId\":1,\"toAccountId\":2,\"amount\":1000.50,"
                + "\"memo\":\"memo\",\"category\":\"FOOD\",\"categoryManuallyEdited\":true}");
        assertThat(written.json).contains("\"amount\":1000.50");
        assertThat(written.typeId).isEqualTo(TransferEvent.class.getName());
    }

    @Test
    void timesAreWrittenAsArrays() {
        assertSameJson(write(new RealtimeTransactionEvent("u1", TIME, "id1", "s", "r", new BigDecimal("10"), "SUCCESS", 12L)).json,
                "{\"uid\":\"u1\",\"time\":[2026,12,29,9,5,7,123456789],\"id\":\"id1\",\"sender\":\"s\",\"receiver\":\"r\","
                        + "\"amount\":10,\"status\":\"SUCCESS\",\"responseMs\":12}");
        assertSameJson(write(new RiskDetectionEvent("tx1", "DANGER", "s", "r", new BigDecimal("3000000"), "ETC", "why", TIME)).json,
                "{\"transactionId\":\"tx1\",\"riskLevel\":\"DANGER\",\"sender\":\"s\",\"receiver\":\"r\",\"amount\":3000000,"
                        + "\"category\":\"ETC\",\"reason\":\"why\",\"detectedAt\":[2026,12,29,9,5,7,123456789]}");
        assertSameJson(write(new SystemLogEvent("INFO", "svc", "msg", TIME)).json,
                "{\"level\":\"INFO\",\"service\":\"svc\",\"message\":\"msg\",\"occurredAt\":[2026,12,29,9,5,7,123456789]}");
    }

    @Test
    void writtenMessageIsReadBack() {
        SystemLogEvent log = new SystemLogEvent("INFO", "svc", "msg", TIME);
        TransferEvent transfer = new TransferEvent("req-1", 1L, 2L, new BigDecimal("1000.50"), "memo", "FOOD", true);

        assertThat(read(write(log).json, SystemLogEvent.class.getName())).isEqualTo(log);
        assertThat(read(write(transfer).json, TransferEvent.class.getName())).isEqualTo(transfer);
    }

    /** 값이 빠진 기본형 필드는 예전처럼 기본값으로 채운다. Jackson 3 기본 설정으로는 실패해 메시지가 DLT 로 빠진다. */
    @Test
    void missingPrimitiveFieldsFallBackToDefaults() {
        Object read = read("{\"requestId\":\"req-1\",\"fromAccountId\":1,\"toAccountId\":2,\"amount\":1000}",
                TransferEvent.class.getName());

        assertThat(read).isEqualTo(new TransferEvent("req-1", 1L, 2L, new BigDecimal("1000"), null, null, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"2026-12-29T09:05:07.123456789\"",
            "[2026,12,29,9,5,7,123456789]"})
    void readsBothTimeFormats(String time) {
        Object read = read("{\"level\":\"INFO\",\"service\":\"svc\",\"message\":\"m\",\"occurredAt\":" + time + "}",
                SystemLogEvent.class.getName());

        assertThat(read).isEqualTo(new SystemLogEvent("INFO", "svc", "m", TIME));
    }

    @Test
    void ignoresUnknownFields() {
        Object read = read("{\"level\":\"INFO\",\"service\":\"svc\",\"message\":\"m\",\"unknownField\":1}",
                SystemLogEvent.class.getName());

        assertThat(read).isEqualTo(new SystemLogEvent("INFO", "svc", "m", null));
    }

    /** 형식이 다른 시각과 타입 헤더가 없는 메시지는 예전처럼 실패해 에러 핸들러(DLT)로 넘어가야 한다. */
    @ParameterizedTest
    @ValueSource(strings = {"\"2026-12-29 09:05:07\"", "\"2026-12-29T09:05:07+09:00\"", "1798506307"})
    void rejectsOtherTimeFormats(String time) {
        String json = "{\"level\":\"INFO\",\"service\":\"svc\",\"message\":\"m\",\"occurredAt\":" + time + "}";

        assertThatThrownBy(() -> read(json, SystemLogEvent.class.getName())).isInstanceOf(RuntimeException.class);
    }

    @Test
    void rejectsMessageWithoutTypeHeader() {
        assertThatThrownBy(() -> read("{\"level\":\"INFO\"}", null)).isInstanceOf(RuntimeException.class);
    }

    private record Written(String json, String typeId) {
    }

    private static Written write(Object event) {
        try (KafkaJsonSerializer serializer = new KafkaJsonSerializer()) {
            serializer.configure(Map.of(), false);
            RecordHeaders headers = new RecordHeaders();
            byte[] payload = serializer.serialize("topic", headers, event);
            Header type = headers.lastHeader(TYPE_HEADER);
            return new Written(new String(payload, StandardCharsets.UTF_8),
                    type == null ? null : new String(type.value(), StandardCharsets.UTF_8));
        }
    }

    private static Object read(String json, String typeId) {
        try (JacksonJsonDeserializer<Object> deserializer = KafkaConfig.jsonDeserializer()) {
            deserializer.configure(Map.of(), false);
            RecordHeaders headers = new RecordHeaders();
            if (typeId != null) {
                headers.add(TYPE_HEADER, typeId.getBytes(StandardCharsets.UTF_8));
            }
            return deserializer.deserialize("topic", headers, json.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** 필드 순서는 읽는 쪽에 영향이 없으므로 내용만 비교한다. */
    private static void assertSameJson(String actual, String expected) {
        JsonMapper mapper = JsonMapper.builder().build();
        assertThat(mapper.readTree(actual)).isEqualTo(mapper.readTree(expected));
    }
}
