package com.tomato.live.dispatch;

import com.tomato.live.location.RiderLocationService;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
    private final int offerExpirySeconds;

    // Preserves compatibility with existing unit tests.
    public DispatchService(
            JdbcClient db,
            RiderGeoService riderGeoService,
            RiderLocationService riderLocationService
    ) {
        this(db, riderGeoService, riderLocationService, 30);
    }

    @Autowired
    public DispatchService(
            JdbcClient db,
            RiderGeoService riderGeoService,
            RiderLocationService riderLocationService,
            @Value("${app.dispatch.offer-expiry-seconds:30}")
            int offerExpirySeconds
    ) {
        if (offerExpirySeconds <= 0) {
            throw new IllegalArgumentException(
                    "Offer expiry must be greater than zero"
            );
        }

        this.db = db;
        this.riderGeoService = riderGeoService;
        this.riderLocationService = riderLocationService;
        this.offerExpirySeconds = offerExpirySeconds;
    }

    @Transactional
    public void dispatchOrder(long orderId) {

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
            log.info(
                    "Dispatch skipped for order {}: status={}, rider={}",
                    orderId,
                    info.status(),
                    info.riderId()
            );
            return;
        }

        // Expire offers whose time limit has passed.
        db.sql("""
                UPDATE delivery_offers
                SET status = 'EXPIRED',
                    responded_at = NOW()
                WHERE order_id = :orderId
                  AND status = 'PENDING'
                  AND expires_at <= NOW()
                """)
                .param("orderId", orderId)
                .update();

        // Do not create another offer while one is active.
        boolean pendingOffer = Boolean.TRUE.equals(
                db.sql("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM delivery_offers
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
            log.info(
                    "Order {} already has an active rider offer",
                    orderId
            );
            return;
        }

        List<Long> nearbyRiders = riderGeoService.findNearbyRiders(
                info.latitude(),
                info.longitude(),
                SEARCH_RADIUS_KM
        );

        for (Long riderId : nearbyRiders) {

            if (!riderLocationService.isRiderOnline(riderId)) {
                continue;
            }

            var rider = db.sql("""
                    SELECT id
                    FROM riders
                    WHERE id = :riderId
                    FOR UPDATE
                    """)
                    .param("riderId", riderId)
                    .query(Long.class)
                    .optional();

            if (rider.isEmpty()) {
                continue;
            }

            // Never send an order again to a rider who declined it.
            boolean alreadyHandled = Boolean.TRUE.equals(
                    db.sql("""
                            SELECT EXISTS (
                                SELECT 1
                                FROM delivery_offers
                                WHERE order_id = :orderId
                                  AND rider_id = :riderId
                                  AND status IN (
                                      'PENDING',
                                      'ACCEPTED',
                                      'DECLINED'
                                  )
                            )
                            """)
                            .param("orderId", orderId)
                            .param("riderId", riderId)
                            .query(Boolean.class)
                            .single()
            );

            if (alreadyHandled) {
                continue;
            }

            Integer pendingCount = db.sql("""
                    SELECT COUNT(*)
                    FROM delivery_offers
                    WHERE rider_id = :riderId
                      AND status = 'PENDING'
                      AND expires_at > NOW()
                    """)
                    .param("riderId", riderId)
                    .query(Integer.class)
                    .single();

            boolean hasCapacity = Boolean.TRUE.equals(
                    db.sql("""
                            SELECT EXISTS (
                                SELECT 1
                                FROM riders
                                WHERE id = :riderId
                                  AND active_load + :pendingCount < capacity
                            )
                            """)
                            .param("riderId", riderId)
                            .param("pendingCount", pendingCount)
                            .query(Boolean.class)
                            .single()
            );

            if (!hasCapacity) {
                log.info(
                        "Rider {} has reached capacity; skipping order {}",
                        riderId,
                        orderId
                );
                continue;
            }

            // Renew an expired offer using configured expiry.
            int updated = db.sql("""
                    UPDATE delivery_offers
                    SET status = 'PENDING',
                        created_at = NOW(),
                        expires_at = NOW()
                            + (:expirySeconds * INTERVAL '1 second'),
                        responded_at = NULL
                    WHERE order_id = :orderId
                      AND rider_id = :riderId
                      AND status = 'EXPIRED'
                    """)
                    .param("expirySeconds", offerExpirySeconds)
                    .param("orderId", orderId)
                    .param("riderId", riderId)
                    .update();

            if (updated == 1) {
                log.info(
                        "Delivery offer renewed: order={}, rider={}",
                        orderId,
                        riderId
                );
                return;
            }

            // Create a new offer using configured expiry.
            int inserted = db.sql("""
                    INSERT INTO delivery_offers
                        (order_id, rider_id, status, expires_at)
                    VALUES
                        (:orderId, :riderId, 'PENDING',
                         NOW() + (:expirySeconds * INTERVAL '1 second'))
                    ON CONFLICT (order_id, rider_id) DO NOTHING
                    """)
                    .param("orderId", orderId)
                    .param("riderId", riderId)
                    .param("expirySeconds", offerExpirySeconds)
                    .update();

            if (inserted == 1) {
                log.info(
                        "Delivery offer created: order={}, rider={}",
                        orderId,
                        riderId
                );
                return;
            }
        }

        log.warn(
                "No eligible nearby riders found for order {}",
                orderId
        );
    }

    private record OrderInfo(
            long id,
            String status,
            Long riderId,
            double latitude,
            double longitude
    ) {}
}
