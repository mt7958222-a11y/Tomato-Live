package com.tomato.live.dispatch;

import com.tomato.live.location.RiderLocationService;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispatchService {

    private static final Logger log =
            LoggerFactory.getLogger(DispatchService.class);

    private static final double SEARCH_RADIUS_KM = 10.0;

    private final JdbcClient db;
    private final RiderGeoService riderGeoService;
    private final RiderLocationService riderLocationService;

    public DispatchService(
            JdbcClient db,
            RiderGeoService riderGeoService,
            RiderLocationService riderLocationService
    ) {
        this.db = db;
        this.riderGeoService = riderGeoService;
        this.riderLocationService = riderLocationService;
    }

    @Transactional
    public void dispatchOrder(long orderId) {

        // Lock the order to prevent concurrent dispatch attempts.
        var order = db.sql("""
                SELECT o.id, o.status, o.rider_id,
                       r.lat, r.lng
                FROM orders o
                JOIN restaurants r ON r.id = o.restaurant_id
                WHERE o.id = :orderId
                FOR UPDATE OF o
                """)
                .param("orderId", orderId)
                .query((rs, rowNum) -> new OrderInfo(
                        rs.getLong("id"),
                        rs.getString("status"),
                        (Long) rs.getObject("rider_id"),
                        rs.getDouble("lat"),
                        rs.getDouble("lng")
                ))
                .optional();

        if (order.isEmpty()) {
            log.warn("Dispatch skipped: order {} not found", orderId);
            return;
        }

        OrderInfo info = order.get();

        if (!"READY".equals(info.status()) || info.riderId() != null) {
            log.info("Dispatch skipped for order {}: status={}, rider={}",
                    orderId, info.status(), info.riderId());
            return;
        }

        // Do not create another offer while one is pending.
        boolean pendingOffer = Boolean.TRUE.equals(
                db.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM delivery_offers
                            WHERE order_id = :orderId
                              AND status = 'PENDING'
                              AND expires_at > NOW()
                        )
                        """)
                        .param("orderId", orderId)
                        .query(Boolean.class)
                        .single()
        );

        if (pendingOffer) {
            log.info("Order {} already has a pending rider offer", orderId);
            return;
        }

        // Redis GEO returns riders in nearest-first order.
        List<Long> nearbyRiders = riderGeoService.findNearbyRiders(
                info.latitude(),
                info.longitude(),
                SEARCH_RADIUS_KM
        );

        for (Long riderId : nearbyRiders) {

            // Ignore riders who have not sent a location recently.
            if (!riderLocationService.isRiderOnline(riderId)) {
                continue;
            }

            // Check capacity and prevent re-offering to the same rider.
            boolean eligible = Boolean.TRUE.equals(
                    db.sql("""
                            SELECT EXISTS (
                                SELECT 1
                                FROM riders r
                                WHERE r.id = :riderId
                                  AND r.active_load < r.capacity
                                  AND NOT EXISTS (
                                      SELECT 1
                                      FROM delivery_offers d
                                      WHERE d.order_id = :orderId
                                        AND d.rider_id = :riderId
                                  )
                            )
                            """)
                            .param("riderId", riderId)
                            .param("orderId", orderId)
                            .query(Boolean.class)
                            .single()
            );

            if (!eligible) {
                continue;
            }

            // Create a 30-second offer.
            int inserted = db.sql("""
                    INSERT INTO delivery_offers
                        (order_id, rider_id, status, expires_at)
                    VALUES
                        (:orderId, :riderId, 'PENDING',
                         NOW() + INTERVAL '30 seconds')
                    ON CONFLICT (order_id, rider_id) DO NOTHING
                    """)
                    .param("orderId", orderId)
                    .param("riderId", riderId)
                    .update();

            if (inserted == 1) {
                log.info(
                        "Delivery offer created: order={}, rider={}, expires in 30 seconds",
                        orderId, riderId
                );
                return;
            }
        }

        log.warn("No eligible nearby riders found for order {}", orderId);
    }

    private record OrderInfo(
            long id,
            String status,
            Long riderId,
            double latitude,
            double longitude
    ) {}
}