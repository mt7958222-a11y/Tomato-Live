package com.tomato.live.order;

import com.tomato.live.common.ApiException;
import com.tomato.live.dispatch.DispatchRequestedEvent;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final JdbcClient db;
    private final ApplicationEventPublisher eventPublisher;

    public OrderController(
            JdbcClient db,
            ApplicationEventPublisher eventPublisher
    ) {
        this.db = db;
        this.eventPublisher = eventPublisher;
    }

    record Item(
            @NotBlank String name,
            @Min(1) @Max(100) int quantity,
            @Min(1) @Max(10_000_000) long unitPrice
    ) {}

    record NewOrder(
            @NotNull Long restaurantId,
            @NotEmpty @Size(max = 50)
            List<@NotNull @Valid Item> items,
            @jakarta.validation.constraints.DecimalMin("-90.0")
            @jakarta.validation.constraints.DecimalMax("90.0")
            Double deliveryLatitude,
            @jakarta.validation.constraints.DecimalMin("-180.0")
            @jakarta.validation.constraints.DecimalMax("180.0")
            Double deliveryLongitude
    ) {
        NewOrder(Long restaurantId, List<Item> items) {
            this(restaurantId, items, null, null);
        }
    }

    record Change(@NotNull OrderStatus status) {}

    // CREATE ORDER
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody NewOrder order
    ) throws Exception {

        if (!role(jwt).equals("CUSTOMER")) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Customers only"
            );
        }

        if ((order.deliveryLatitude() == null) !=
                (order.deliveryLongitude() == null)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Delivery latitude and longitude must be provided together"
            );
        }

        if (key.isBlank() || key.length() > 200) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Idempotency-Key"
            );
        }

        if (db.sql("SELECT COUNT(*) FROM restaurants WHERE id = ?")
                .param(order.restaurantId())
                .query(Long.class)
                .single() == 0) {

            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Unknown restaurant"
            );
        }

        String hash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256")
                        .digest(order.toString().getBytes())
        );

        long total = order.items()
                .stream()
                .mapToLong(item -> item.quantity() * item.unitPrice())
                .sum();

        var id = db.sql(
                "INSERT INTO orders " +
                "(customer_id, restaurant_id, total, idempotency_key, request_hash, " +
                "delivery_latitude, delivery_longitude) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?) " +
                "ON CONFLICT (customer_id, idempotency_key) DO NOTHING " +
                "RETURNING id"
        )
        .params(
                user(jwt),
                order.restaurantId(),
                total,
                key,
                hash,
                order.deliveryLatitude(),
                order.deliveryLongitude()
        )
        .query(Long.class)
        .optional();

        if (id.isPresent()) {

            for (Item item : order.items()) {
                db.sql(
                        "INSERT INTO order_items " +
                        "(order_id, item_name, quantity, unit_price) " +
                        "VALUES (?, ?, ?, ?)"
                )
                .params(
                        id.get(),
                        item.name(),
                        item.quantity(),
                        item.unitPrice()
                )
                .update();
            }

            return view(id.get());
        }

        var old = db.sql(
                "SELECT id, request_hash FROM orders " +
                "WHERE customer_id = ? AND idempotency_key = ?"
        )
        .params(user(jwt), key)
        .query()
        .singleRow();

        if (!hash.equals(old.get("request_hash"))) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Idempotency-Key reused with a different body"
            );
        }

        return view(((Number) old.get("id")).longValue());
    }

    // LIST ORDERS
    @GetMapping
    public List<Map<String, Object>> list(
            @AuthenticationPrincipal Jwt jwt
    ) {

        String where = switch (role(jwt)) {
            case "CUSTOMER" -> "customer_id = ?";
            case "RESTAURANT" -> "restaurant_id = ?";
            case "RIDER" -> "rider_id = ?";
            case "ADMIN" -> "? IS NOT NULL";
            default -> "false AND ? = 0";
        };

        return db.sql(
                "SELECT id, status, total, paid, rider_id " +
                "FROM orders WHERE " + where +
                " ORDER BY id DESC LIMIT 50"
        )
        .param(user(jwt))
        .query()
        .listOfRows();
    }

    // GET SINGLE ORDER
    @GetMapping("/{id}")
    public Map<String, Object> get(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable long id
    ) {

        authorize(jwt, id, "");

        return view(id);
    }

    // UPDATE ORDER STATUS
    @PostMapping("/{id}/status")
    @Transactional
    public Map<String, Object> status(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable long id,
            @Valid @RequestBody Change change
    ) {

        var order = authorize(jwt, id, " FOR UPDATE");

        var from = OrderStatus.valueOf(
                (String) order.get("status")
        );

        if (!from.allows(change.status(), role(jwt))) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Illegal transition " +
                    from + " -> " + change.status()
            );
        }

        if (change.status() == OrderStatus.ACCEPTED &&
                !(Boolean) order.get("paid")) {

            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Payment has not succeeded"
            );
        }

        db.sql(
                "UPDATE orders SET status = ? WHERE id = ?"
        )
        .params(change.status().name(), id)
        .update();

        // Release rider capacity after completion or cancellation.
        if (order.get("rider_id") != null &&
                (change.status() == OrderStatus.DELIVERED ||
                 change.status() == OrderStatus.CANCELLED)) {

            db.sql(
                    "UPDATE riders " +
                    "SET active_load = active_load - 1 " +
                    "WHERE id = ? AND active_load > 0"
            )
            .param(order.get("rider_id"))
            .update();
        }

        // Publish dispatch event only when order becomes READY.
        if (change.status() == OrderStatus.READY) {

            eventPublisher.publishEvent(
                    new DispatchRequestedEvent(id)
            );
        }

        return view(id);
    }
    // RETRY DISPATCH (ADMIN ONLY)
@PostMapping("/{id}/dispatch/retry")
@Transactional
public Map<String, Object> retryDispatch(
        @AuthenticationPrincipal Jwt jwt,
        @PathVariable long id
) {
    if (!role(jwt).equals("ADMIN")) {
        throw new ApiException(
                HttpStatus.FORBIDDEN,
                "Admins only"
        );
    }

    var order = authorize(jwt, id, " FOR UPDATE");

    if (!"READY".equals(order.get("status")) ||
            order.get("rider_id") != null) {
        throw new ApiException(
                HttpStatus.CONFLICT,
                "Order must be READY and unassigned"
        );
    }

    eventPublisher.publishEvent(
            new DispatchRequestedEvent(id)
    );

    return Map.of(
            "success", true,
            "order_id", id,
            "message", "Dispatch retry requested"
    );
}

    // AUTHORIZE ORDER ACCESS
    private Map<String, Object> authorize(
            Jwt jwt,
            long id,
            String lock
    ) {

        var rows = db.sql(
                "SELECT * FROM orders WHERE id = ?" + lock
        )
        .param(id)
        .query()
        .listOfRows();

        String column = switch (role(jwt)) {
            case "CUSTOMER" -> "customer_id";
            case "RESTAURANT" -> "restaurant_id";
            case "RIDER" -> "rider_id";
            default -> null;
        };

        if (rows.isEmpty() ||
                (column != null &&
                !Long.valueOf(user(jwt))
                        .equals(rows.get(0).get(column)))) {

            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "Order not found"
            );
        }

        return rows.get(0);
    }

    // ORDER RESPONSE
    private Map<String, Object> view(long id) {

        return db.sql(
                "SELECT id, status, total, restaurant_id, rider_id, paid " +
                "FROM orders WHERE id = ?"
        )
        .param(id)
        .query()
        .singleRow();
    }

    private static long user(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    private static String role(Jwt jwt) {
        return jwt.getClaimAsString("role");
    }
}
