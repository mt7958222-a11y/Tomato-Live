package com.tomato.live.payment;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.common.ApiException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.simple.JdbcClient;

@ExtendWith(MockitoExtension.class)
class WebhookControllerTest {

    private static final String SECRET = "test-webhook-secret";

    @Mock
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

        String timestamp = Long.toString(
                Instant.now().getEpochSecond()
        );

        String header = signature(timestamp, body);

        assertThrows(
                ApiException.class,
                () -> controller.receive(header, body)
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

        String timestamp = Long.toString(
                Instant.now().getEpochSecond()
        );

        String header = signature(timestamp, body);

        assertThrows(
                ApiException.class,
                () -> controller.receive(header, body)
        );

        verifyNoInteractions(db);
    }
}