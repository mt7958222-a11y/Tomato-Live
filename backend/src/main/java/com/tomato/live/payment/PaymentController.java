package com.tomato.live.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.common.ApiException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {
        private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(10))
            .build();

    private final JdbcClient db;
    private final ObjectMapper json;
    private final String keyId;
    private final String keySecret;

    public PaymentController(
            JdbcClient db,
            ObjectMapper json,
            @Value("${app.razorpay.key-id:}") String keyId,
            @Value("${app.razorpay.key-secret:}") String keySecret
    ) {
        this.db = db;
        this.json = json;
        this.keyId = keyId;
        this.keySecret = keySecret;
    }

    record VerifyRequest(
            @Positive long orderId,
            @NotBlank
            @Pattern(regexp = "order_[A-Za-z0-9]+")
            String razorpayOrderId,
            @NotBlank
            @Pattern(regexp = "pay_[A-Za-z0-9]+")
            String razorpayPaymentId,
            @NotBlank
            @Pattern(regexp = "[a-fA-F0-9]{64}")
            String razorpaySignature
    ) {}

    @PostMapping("/orders/{orderId}/create")
    @Transactional
    public Map<String, Object> createOrder(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable long orderId
    ) throws IOException {

        requireCustomer(jwt);
        requireKeys();

        var rows = db.sql("""
                SELECT id, total, paid, status
                FROM orders
                WHERE id = ? AND customer_id = ?
                FOR UPDATE
                """)
                .params(orderId, user(jwt))
                .query()
                .listOfRows();

        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Order not found");
        }

        var order = rows.get(0);
        long amount = ((Number) order.get("total")).longValue();

        if (Boolean.TRUE.equals(order.get("paid"))) {
            throw new ApiException(HttpStatus.CONFLICT, "Order is already paid");
        }

        if (amount <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid order amount");
        }

        if (!"PLACED".equals(order.get("status"))) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Payment is available only for newly placed orders"
            );
        }
// Reuse the latest existing payment attempt to prevent duplicates.
var existingAttempts = db.sql("""
        SELECT gateway_order_id, amount
        FROM payment_attempts
        WHERE order_id = ?
          AND customer_id = ?
          AND status = 'CREATED'
        ORDER BY created_at DESC, id DESC
        LIMIT 1
        FOR UPDATE
        """)
        .params(orderId, user(jwt))
        .query()
        .listOfRows();

if (!existingAttempts.isEmpty()) {
    var existing = existingAttempts.get(0);

    long existingAmount =
            ((Number) existing.get("amount")).longValue();

    if (existingAmount == amount) {
        return Map.of(
                "key_id", keyId,
                "razorpay_order_id", existing.get("gateway_order_id"),
                "amount", amount,
                "currency", "INR",
                "order_id", orderId
        );
    }
}

        try {
            String credentials = credentials();

            String payload = json.writeValueAsString(Map.of(
                    "amount", amount,
                    "currency", "INR",
                    "receipt", "tomato_order_" + orderId
            ));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.razorpay.com/v1/orders"))
                    .timeout(java.time.Duration.ofSeconds(20))
                    .header("Authorization", "Basic " + credentials)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response = HTTP.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );


if (response.statusCode() < 200 || response.statusCode() >= 300) {
    String errorCode = "UNKNOWN";
    String description = "No description";
    String field = "UNKNOWN";
    String reason = "UNKNOWN";

    try {
        JsonNode errorResponse = json.readTree(response.body());
        JsonNode error = errorResponse.path("error");

        errorCode = error.path("code").asText("UNKNOWN");
        description = error.path("description").asText("No description");
        field = error.path("field").asText("UNKNOWN");
        reason = error.path("reason").asText("UNKNOWN");
    } catch (Exception ignored) {
        // Never log the raw response.
    }

    log.error(
            "Razorpay order failed: status={}, code={}, description={}, field={}, reason={}, amount={}",
            response.statusCode(),
            errorCode,
            description,
            field,
            reason,
            amount
    );

    throw new ApiException(
            HttpStatus.BAD_GATEWAY,
            "Razorpay could not create the payment order"
    );
}


            JsonNode result = json.readTree(response.body());

            String gatewayOrderId = result.path("id").asText();
            long gatewayAmount = result.path("amount").asLong();

            if (gatewayOrderId.isBlank()
                    || gatewayAmount != amount
                    || !"INR".equals(result.path("currency").asText())) {
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        "Invalid Razorpay order response"
                );
            }

            db.sql("""
                    INSERT INTO payment_attempts
                    (order_id, customer_id, gateway_order_id, amount, status)
                    VALUES (?, ?, ?, ?, 'CREATED')
                    """)
                    .params(orderId, user(jwt), gatewayOrderId, amount)
                    .update();

            return Map.of(
                    "key_id", keyId,
                    "razorpay_order_id", gatewayOrderId,
                    "amount", amount,
                    "currency", "INR",
                    "order_id", orderId
            );

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment service interrupted"
            );
        }
    }

    @PostMapping("/verify")
    @Transactional
    public Map<String, Object> verifyPayment(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody VerifyRequest request
    ) throws GeneralSecurityException {

        requireCustomer(jwt);
        requireKeys();

        String expectedSignature = signature(
                request.razorpayOrderId() + "|" +
                request.razorpayPaymentId()
        );

        byte[] expected = HexFormat.of().parseHex(expectedSignature);
        byte[] supplied = HexFormat.of().parseHex(request.razorpaySignature());

        if (!MessageDigest.isEqual(expected, supplied)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Payment signature verification failed"
            );
        }

        var rows = db.sql("""
                SELECT id, amount, status, gateway_payment_id
                FROM payment_attempts
                WHERE order_id = ?
                  AND customer_id = ?
                  AND gateway_order_id = ?
                FOR UPDATE
                """)
                .params(
                        request.orderId(),
                        user(jwt),
                        request.razorpayOrderId()
                )
                .query()
                .listOfRows();

        if (rows.isEmpty()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "Payment attempt not found"
            );
        }

        var attempt = rows.get(0);

        if ("PAID".equals(attempt.get("status"))) {
            if (request.razorpayPaymentId().equals(
                    attempt.get("gateway_payment_id"))) {
                return Map.of(
                        "success", true,
                        "duplicate", true,
                        "order_id", request.orderId()
                );
            }

            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Payment attempt already completed"
            );
        }

        if (!"CREATED".equals(attempt.get("status"))) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Payment attempt is not active"
            );
        }

        long expectedAmount = ((Number) attempt.get("amount")).longValue();

        JsonNode payment = fetchRazorpayPayment(request.razorpayPaymentId());

        if (!request.razorpayPaymentId().equals(payment.path("id").asText())
                || !request.razorpayOrderId().equals(payment.path("order_id").asText())
                || payment.path("amount").asLong() != expectedAmount
                || !"INR".equals(payment.path("currency").asText())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Razorpay payment details do not match this order"
            );
        }

        if (!"captured".equals(payment.path("status").asText())
                || !payment.path("captured").asBoolean(false)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Payment is not captured yet"
            );
        }

        int orderUpdated = db.sql("""
                UPDATE orders
                SET paid = TRUE
                WHERE id = ?
                  AND customer_id = ?
                  AND paid = FALSE
                  AND status = 'PLACED'
                """)
                .params(request.orderId(), user(jwt))
                .update();

        if (orderUpdated != 1) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Order could not be marked as paid"
            );
        }

        int attemptUpdated = db.sql("""
                UPDATE payment_attempts
                SET gateway_payment_id = ?,
                    status = 'PAID',
                    updated_at = NOW()
                WHERE id = ?
                  AND status = 'CREATED'
                """)
                .params(request.razorpayPaymentId(), attempt.get("id"))
                .update();

        if (attemptUpdated != 1) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Payment attempt was already processed"
            );
        }

        return Map.of(
                "success", true,
                "duplicate", false,
                "order_id", request.orderId(),
                "message", "Payment verified successfully"
        );
    }

    private JsonNode fetchRazorpayPayment(String paymentId) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(
                            "https://api.razorpay.com/v1/payments/" + paymentId
                    ))
                    .timeout(java.time.Duration.ofSeconds(20))
                    .header("Authorization", "Basic " + credentials())
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        "Could not verify payment with Razorpay"
                );
            }

            return json.readTree(response.body());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment verification interrupted"
            );
        } catch (IOException e) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "Could not contact Razorpay"
            );
        }
    }

    private String credentials() {
        return Base64.getEncoder().encodeToString(
                (keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8)
        );
    }

    private String signature(String payload)
            throws GeneralSecurityException {

        Mac mac = Mac.getInstance("HmacSHA256");

        mac.init(new SecretKeySpec(
                keySecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        ));

        return HexFormat.of().formatHex(
                mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))
        );
    }

    private void requireKeys() {
        if (keyId.isBlank() || keySecret.isBlank()) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Razorpay is not configured"
            );
        }
    }

    private static void requireCustomer(Jwt jwt) {
        if (jwt == null || !"CUSTOMER".equals(jwt.getClaimAsString("role"))) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Customers only"
            );
        }
    }

    private static long user(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
