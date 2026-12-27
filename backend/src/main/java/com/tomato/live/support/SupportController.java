package com.tomato.live.support;

import com.tomato.live.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

@RestController
@RequestMapping("/api/support")
public class SupportController {
    private final JdbcClient db;
    private final RestClient rest;
    private final String apiKey;
    private final String model;
    private static final Logger log = LoggerFactory.getLogger(SupportController.class);

    public SupportController(JdbcClient db,
            @Value("${app.ai.api-key:}") String apiKey,
            @Value("${app.ai.model:openai/gpt-oss-120b}") String model,
            RestClient.Builder builder) {
        this.db = db;
        this.apiKey = apiKey;
        this.model = model;
        this.rest = builder.baseUrl("https://api.groq.com/openai/v1").build();
    }

    public record AskRequest(@NotNull Long orderId,
                             @NotBlank @Size(max = 1000) String question) {}

    @PostMapping("/ask")
    public Map<String, Object> ask(@AuthenticationPrincipal Jwt jwt,
                                   @Valid @RequestBody AskRequest request) {
        if (!"CUSTOMER".equals(jwt.getClaimAsString("role"))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Customer support is available to customers only");
        }
        long customerId = Long.parseLong(jwt.getSubject());
        var order = db.sql("""
        SELECT id, status, paid, rider_id, total, delivery_latitude, delivery_longitude
        FROM orders WHERE id = ? AND customer_id = ?
        """)
        .params(request.orderId(), customerId)
        .query((rs, rowNum) -> {
            Map<String, Object> row = new java.util.HashMap<>();
            row.put("id", rs.getLong("id"));
            row.put("status", rs.getString("status"));
            row.put("paid", rs.getBoolean("paid"));
            row.put("rider_id", rs.getObject("rider_id"));
            row.put("total", rs.getObject("total"));
            row.put("delivery_latitude", rs.getObject("delivery_latitude"));
            row.put("delivery_longitude", rs.getObject("delivery_longitude"));
            return row;
        })
        .optional();
        if (order.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "Order not found");

        Map<String, Object> facts = order.get();
        String factsText = "Order " + facts.get("id") + ": status=" + facts.get("status")
                + ", payment=" + (Boolean.TRUE.equals(facts.get("paid")) ? "paid" : "not confirmed as paid")
                + ", rider_id=" + facts.get("rider_id") + ", total_paise=" + facts.get("total")
                + ", destination_coordinates=" + (facts.get("delivery_latitude") == null ? "not provided" : "provided");

        String answer;
        String mode = "GROUNDED_FALLBACK";
        if (apiKey == null || apiKey.isBlank()) {
            answer = fallback(facts, request.question());
        } else {
            try {
                var response = rest.post().uri("/chat/completions")
                        .header("Authorization", "Bearer " + apiKey)
                        .body(Map.of("model", model, "temperature", 0.1,
                                "messages", new Object[]{
                                        Map.of("role", "system", "content", "You are Tomato Live customer support. Answer only from the supplied database facts. Never infer missing status, rider location, or ETA. If facts do not answer the question, say so and suggest contacting support. Keep answers concise."),
                                        Map.of("role", "user", "content", "Verified order facts: " + factsText + "\nCustomer question: " + request.question())
                                }))
                        .retrieve().body(com.fasterxml.jackson.databind.JsonNode.class);
                answer = response.path("choices").path(0).path("message").path("content").asText("");
                if (answer.isBlank()) throw new IllegalStateException("Empty AI response");
                mode = "GROQ_AI";
                        } catch (Exception ex) {
                log.warn("Groq support request failed; using grounded fallback ({})",
                        ex.getClass().getSimpleName());
                answer = fallback(facts, request.question());
                mode = "GROUNDED_FALLBACK";
            }
        }
        return Map.of("order_id", request.orderId(), "answer", answer,
                "source", mode, "grounded_in_order_data", true);
    }

    private String fallback(Map<String, Object> facts, String question) {
        String status = String.valueOf(facts.get("status"));
        Object rider = facts.get("rider_id");
        if (status.equals("DELIVERED")) return "Your order is marked as delivered in our system. If you have not received it, please contact customer support for a manual investigation.";
        if (status.equals("CANCELLED")) return "Your order is marked as cancelled in our system. Please contact customer support if you need help with the payment or refund.";
        if (rider == null) return "Your order is currently " + status + " and no rider is assigned yet. Live rider tracking and an arrival estimate are not available until a rider is assigned.";
        return "Your order is currently " + status + ". Rider " + rider + " is assigned. This support response does not have a verified live location or ETA; open Live delivery tracking for the latest available information.";
    }
}
