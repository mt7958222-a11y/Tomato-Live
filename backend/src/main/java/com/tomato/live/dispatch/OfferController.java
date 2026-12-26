package com.tomato.live.dispatch;

import com.tomato.live.common.ApiException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class OfferController {

    private final JdbcClient db;

    public OfferController(JdbcClient db) {
        this.db = db;
    }

    // ACCEPT DELIVERY OFFER
    @PostMapping("/api/orders/{id}/offer/accept")
    @Transactional
    public Map<String, Object> accept(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable long id
    ) {

        long riderId = getRiderId(jwt);

        // 1. Lock order first.
        var order = db.sql("""
                SELECT id
                FROM orders
                WHERE id = :orderId
                  AND status = 'READY'
                  AND rider_id IS NULL
                FOR UPDATE
                """)
                .param("orderId", id)
                .query(Long.class)
                .optional();

        if (order.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Order is not available"
            );
        }

        // 2. Lock rider.
        var rider = db.sql("""
                SELECT id, capacity, active_load
                FROM riders
                WHERE id = :riderId
                FOR UPDATE
                """)
                .param("riderId", riderId)
                .query(riderInfoRowMapper())
                .optional();

        if (rider.isEmpty()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "Rider not found"
            );
        }

        RiderInfo info = rider.get();

        // 3. Check rider capacity.
        if (info.activeLoad() >= info.capacity()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Rider is at capacity"
            );
        }

        // 4. Accept valid offer.
        int accepted = db.sql("""
                UPDATE delivery_offers
                SET status = 'ACCEPTED',
                    responded_at = NOW()
                WHERE order_id = :orderId
                  AND rider_id = :riderId
                  AND status = 'PENDING'
                  AND expires_at > NOW()
                """)
                .param("orderId", id)
                .param("riderId", riderId)
                .update();

        if (accepted != 1) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "No active offer"
            );
        }

        // 5. Increase active delivery count.
        int updated = db.sql("""
                UPDATE riders
                SET active_load = active_load + 1
                WHERE id = :riderId
                  AND active_load < capacity
                """)
                .param("riderId", riderId)
                .update();

        if (updated != 1) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Rider is at capacity"
            );
        }

        // 6. Assign order.
        int assigned = db.sql("""
                UPDATE orders
                SET rider_id = :riderId
                WHERE id = :orderId
                  AND rider_id IS NULL
                  AND status = 'READY'
                """)
                .param("riderId", riderId)
                .param("orderId", id)
                .update();

        if (assigned != 1) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Order assignment failed"
            );
        }

        return Map.of(
                "success", true,
                "order_id", id,
                "rider_id", riderId,
                "message", "Delivery offer accepted"
        );
    }

    // REJECT DELIVERY OFFER
    @PostMapping("/api/orders/{id}/offer/reject")
    @Transactional
    public Map<String, Object> reject(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable long id
    ) {

        long riderId = getRiderId(jwt);

        // 1. Lock order first to coordinate with dispatch.
        var order = db.sql("""
                SELECT id
                FROM orders
                WHERE id = :orderId
                  AND status = 'READY'
                  AND rider_id IS NULL
                FOR UPDATE
                """)
                .param("orderId", id)
                .query(Long.class)
                .optional();

        if (order.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Order is not available"
            );
        }

        // 2. Reject only this rider's active offer.
        int rejected = db.sql("""
                UPDATE delivery_offers
                SET status = 'DECLINED',
                    responded_at = NOW()
                WHERE order_id = :orderId
                  AND rider_id = :riderId
                  AND status = 'PENDING'
                  AND expires_at > NOW()
                """)
                .param("orderId", id)
                .param("riderId", riderId)
                .update();

        if (rejected != 1) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "No active offer to reject"
            );
        }

        return Map.of(
                "success", true,
                "order_id", id,
                "rider_id", riderId,
                "message", "Delivery offer rejected"
        );
    }

    // EXTRACTED ROW MAPPER FOR DIRECT UNIT TESTING
    static RowMapper<RiderInfo> riderInfoRowMapper() {
        return (rs, rowNum) -> new RiderInfo(
                rs.getLong("id"),
                rs.getInt("capacity"),
                rs.getInt("active_load")
        );
    }

    // VALIDATE RIDER IDENTITY
    private long getRiderId(Jwt jwt) {

        if (jwt == null ||
                !"RIDER".equals(jwt.getClaimAsString("role"))) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Riders only"
            );
        }

        try {
            return Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException ex) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid rider identity"
            );
        }
    }

    record RiderInfo(
            long id,
            int capacity,
            int activeLoad
    ) {}
}