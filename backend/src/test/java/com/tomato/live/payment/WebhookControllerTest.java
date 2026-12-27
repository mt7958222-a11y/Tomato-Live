package com.tomato.live.payment;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.common.ApiException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.simple.JdbcClient;

@ExtendWith(MockitoExtension.class)
class WebhookControllerTest {

    private static final String SECRET = "test-webhook-secret";
    private static final long ORDER_ID = 123L;
    private static final long ORDER_TOTAL = 12000L;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    JdbcClient db;

    private WebhookController controller;

    @BeforeEach
    void setUp() {
        controller = new WebhookController(
                db,
                new ObjectMapper(),
                SECRET
        );
    }

    private String signature(String timestamp, byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");

        mac.init(new SecretKeySpec(
                SECRET.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        ));

        mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));

        String hash = HexFormat.of().formatHex(mac.doFinal(body));

        return "t=" + timestamp + ",v1=" + hash;
    }

    private byte[] validBody(String eventId, long orderId, long amount) {
        return """
                {
                    "id": "%s",
                    "type": "payment.succeeded",
                    "data": {
                        "order_id": %d,
                        "amount": %d
                    }
                }
                """.formatted(eventId, orderId, amount)
                .getBytes(StandardCharsets.UTF_8);
    }

    private String currentSignature(byte[] body) throws Exception {
        return signature(
                Long.toString(Instant.now().getEpochSecond()),
                body
        );
    }

    @Test
    void rejectsMalformedSignature() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        assertThrows(
                ApiException.class,
                () -> controller.receive("invalid-signature", body)
        );

        verifyNoInteractions(db);
    }

    @Test
    void rejectsInvalidHmacSignature() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        String header = "t=" + Instant.now().getEpochSecond()
                + ",v1=" + "0".repeat(64);

        assertThrows(
                ApiException.class,
                () -> controller.receive(header, body)
        );

        verifyNoInteractions(db);
    }

    @Test
    void rejectsStaleTimestamp() throws Exception {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        String oldTimestamp = Long.toString(
                Instant.now().getEpochSecond() - 600
        );

        String header = signature(oldTimestamp, body);

        assertThrows(
                ApiException.class,
                () -> controller.receive(header, body)
        );

        verifyNoInteractions(db);
    }

    @Test
    void rejectsUnsupportedPaymentEvent() throws Exception {
        byte[] body = """
                {
                    "id": "event_test_1",
                    "type": "payment.failed"
                }
                """.getBytes(StandardCharsets.UTF_8);

        assertThrows(
                ApiException.class,
                () -> controller.receive(currentSignature(body), body)
        );

        verifyNoInteractions(db);
    }

    @Test
    void rejectsEventWithoutId() throws Exception {
        byte[] body = """
                {
                    "type": "payment.succeeded"
                }
                """.getBytes(StandardCharsets.UTF_8);

        assertThrows(
                ApiException.class,
                () -> controller.receive(currentSignature(body), body)
        );

        verifyNoInteractions(db);
    }

    @Test
void processesSuccessfulPayment() throws Exception {
    byte[] body = validBody("event_success", ORDER_ID, ORDER_TOTAL);

    when(db.sql(contains("insert into webhook_events"))
            .param(any())
            .update()).thenReturn(1);

    when(db.sql(contains("select total from orders"))
            .param(any())
            .query(Long.class)
            .optional()).thenReturn(Optional.of(ORDER_TOTAL));

    when(db.sql(contains("update orders set paid=true"))
            .param(any())
            .update()).thenReturn(1);

    var result = controller.receive(currentSignature(body), body);

    assertEquals(true, result.get("received"));
    assertEquals(false, result.get("duplicate"));

    verify(db).sql(contains("update orders set paid=true"));
}

    @Test
    void returnsDuplicateWhenEventAlreadyExists() throws Exception {
        byte[] body = validBody("event_duplicate", ORDER_ID, ORDER_TOTAL);

        when(db.sql(contains("insert into webhook_events"))
                .param(any())
                .update()).thenReturn(0);

        var result = controller.receive(currentSignature(body), body);

        assertEquals(true, result.get("received"));
        assertEquals(true, result.get("duplicate"));

        verify(db, never()).sql(contains("select total from orders"));
        verify(db, never()).sql(contains("update orders set paid=true"));
    }

    @Test
    void rejectsPaymentWhenOrderDoesNotExist() throws Exception {
        byte[] body = validBody("event_missing_order", ORDER_ID, ORDER_TOTAL);

        when(db.sql(contains("insert into webhook_events"))
                .param(any())
                .update()).thenReturn(1);

        when(db.sql(contains("select total from orders"))
                .param(any())
                .query(Long.class)
                .optional()).thenReturn(Optional.empty());

        assertThrows(
                ApiException.class,
                () -> controller.receive(currentSignature(body), body)
        );
    }

    @Test
    void rejectsPaymentWhenAmountDoesNotMatch() throws Exception {
        byte[] body = validBody("event_wrong_amount", ORDER_ID, 10000L);

        when(db.sql(contains("insert into webhook_events"))
                .param(any())
                .update()).thenReturn(1);

        when(db.sql(contains("select total from orders"))
                .param(any())
                .query(Long.class)
                .optional()).thenReturn(Optional.of(ORDER_TOTAL));

        assertThrows(
                ApiException.class,
                () -> controller.receive(currentSignature(body), body)
        );

        verify(db, never()).sql(contains("update orders set paid=true"));
    }

    @Test
    void rejectsMalformedJson() throws Exception {
        byte[] body = "{invalid-json}".getBytes(StandardCharsets.UTF_8);

        assertThrows(
                Exception.class,
                () -> controller.receive(currentSignature(body), body)
        );

        verifyNoInteractions(db);
    }

    @Test
    void rejectsBlankEventId() throws Exception {
        byte[] body = """
                {"id":"  ","type":"payment.succeeded","data":{"order_id":123,"amount":12000}}
                """.getBytes(StandardCharsets.UTF_8);
        assertThrows(ApiException.class, () -> controller.receive(currentSignature(body), body));
        verifyNoInteractions(db);
    }

    @Test
    void rejectsMissingPaymentData() throws Exception {
        byte[] body = """
                {"id":"event_missing_data","type":"payment.succeeded","data":{"order_id":123}}
                """.getBytes(StandardCharsets.UTF_8);
        assertThrows(ApiException.class, () -> controller.receive(currentSignature(body), body));
        verifyNoInteractions(db);
    }

    @Test
    void rejectsNonPositiveOrderId() throws Exception {
        byte[] body = validBody("event_bad_order", 0, ORDER_TOTAL);
        assertThrows(ApiException.class, () -> controller.receive(currentSignature(body), body));
        verifyNoInteractions(db);
    }

    @Test
    void rejectsNonNumericAmount() throws Exception {
        byte[] body = """
                {"id":"event_string_amount","type":"payment.succeeded","data":{"order_id":123,"amount":"12000"}}
                """.getBytes(StandardCharsets.UTF_8);
        assertThrows(ApiException.class, () -> controller.receive(currentSignature(body), body));
        verifyNoInteractions(db);
    }

    @Test
    void rejectsTamperedBodyEvenWhenSignatureWasForOriginalBody() throws Exception {
        byte[] original = validBody("event_tamper", ORDER_ID, ORDER_TOTAL);
        byte[] tampered = validBody("event_tamper", ORDER_ID, 1);
        String header = currentSignature(original);
        assertThrows(ApiException.class, () -> controller.receive(header, tampered));
        verifyNoInteractions(db);
    }

}