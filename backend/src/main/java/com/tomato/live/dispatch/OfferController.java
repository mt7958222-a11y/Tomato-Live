package com.tomato.live.dispatch;

import com.tomato.live.common.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class OfferController {
    private final JdbcClient db;

    public OfferController(JdbcClient db) { this.db = db; }

    @PostMapping("/api/orders/{id}/offer/accept")
    @Transactional
    public Map<String, Object> accept(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        if (!"RIDER".equals(jwt.getClaimAsString("role")))
            throw new ApiException(HttpStatus.FORBIDDEN, "Riders only");
        long rider = Long.parseLong(jwt.getSubject());

        // Lock the order first, as dispatch does
        if (db.sql("select id from orders where id=? and status='READY' and rider_id is null for update")
                .param(id).query(Long.class).optional().isEmpty())
            throw new ApiException(HttpStatus.CONFLICT, "Order is not available");

        if (db.sql("update delivery_offers set status='ACCEPTED' where order_id=? and rider_id=? "
                + "and status='PENDING' and expires_at > now()").params(id, rider).update() != 1)
            throw new ApiException(HttpStatus.CONFLICT, "No active offer");

        if (db.sql("update riders set active_load=active_load+1 where id=? and active_load<capacity")
                .param(rider).update() != 1)
            throw new ApiException(HttpStatus.CONFLICT, "Rider is at capacity");

        db.sql("update orders set rider_id=? where id=?").params(rider, id).update();
        return Map.of("order_id", id, "rider_id", rider);
    }
}