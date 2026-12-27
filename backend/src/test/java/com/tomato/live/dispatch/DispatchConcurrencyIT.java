package com.tomato.live.dispatch;

import com.tomato.live.location.RiderLocationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "app.jwt-secret=integration-test-jwt-secret-at-least-32-characters",
                "app.webhook-secret=integration-test-webhook-secret-at-least-32",
                "spring.rabbitmq.dynamic=false",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "spring.rabbitmq.listener.direct.auto-startup=false",
                "spring.main.web-application-type=servlet",
                "app.dispatch.offer-expiry-seconds=300"
        }
)
class DispatchConcurrencyIT {

    private static final int RIDER_COUNT = 100;
    private static final int ORDER_COUNT = 300;
    private static final int THREAD_COUNT = 64;

    private static final double LATITUDE = 26.847;
    private static final double LONGITUDE = 80.9465;

    @Autowired
    JdbcClient db;

    @Autowired
    DispatchService dispatchService;

    @Autowired
    RiderLocationService riderLocationService;

    @MockBean
    OfferRetryJob offerRetryJob;

    @Test
    void dispatches300OrdersWithoutDuplicateOffersOrCapacityViolations()
            throws Exception {

        String prefix = "stress-" + UUID.randomUUID() + "-";

        List<Long> riderIds = new ArrayList<>();
        List<Long> orderIds = new ArrayList<>();

        ExecutorService executor =
                Executors.newFixedThreadPool(THREAD_COUNT);

        try {
            System.out.println("Creating 100 temporary riders...");

            for (int i = 0; i < RIDER_COUNT; i++) {

                long riderId = db.sql("""
                        INSERT INTO users(name, email, password_hash, role)
                        VALUES (:name, :email, :password, 'RIDER')
                        RETURNING id
                        """)
                        .param("name", "Stress Rider " + i)
                        .param("email", prefix + "rider-" + i + "@tomato.test")
                        .param("password", "stress-test-only")
                        .query(Long.class)
                        .single();

                db.sql("""
                        INSERT INTO riders(id, capacity, active_load)
                        VALUES (:id, 3, 0)
                        """)
                        .param("id", riderId)
                        .update();

                riderIds.add(riderId);

                riderLocationService.updateLocation(
                        riderId, LATITUDE, LONGITUDE
                );
            }

            System.out.println("Creating 300 temporary READY orders...");

            for (int i = 0; i < ORDER_COUNT; i++) {

                long orderId = db.sql("""
                        INSERT INTO orders(
                            customer_id,
                            restaurant_id,
                            status,
                            total,
                            paid,
                            idempotency_key,
                            request_hash,
                            delivery_latitude,
                            delivery_longitude
                        )
                        VALUES (
                            2, 53, 'READY', 1000, TRUE,
                            :key, 'stress-test',
                            :latitude, :longitude
                        )
                        RETURNING id
                        """)
                        .param("key", prefix + "order-" + i)
                        .param("latitude", LATITUDE)
                        .param("longitude", LONGITUDE)
                        .query(Long.class)
                        .single();

                orderIds.add(orderId);
            }

            System.out.println("Starting 300 concurrent dispatch requests...");

            long start = System.nanoTime();

            CountDownLatch ready = new CountDownLatch(THREAD_COUNT);
            CountDownLatch startSignal = new CountDownLatch(1);

            List<Future<?>> futures = new ArrayList<>();

            for (Long orderId : orderIds) {

                futures.add(executor.submit(() -> {
                    ready.countDown();

                    if (!startSignal.await(60, TimeUnit.SECONDS)) {
                        throw new IllegalStateException(
                                "Dispatch start signal timed out"
                        );
                    }

                    dispatchService.dispatchOrder(orderId);
                    return null;
                }));
            }

            assertTrue(
                    ready.await(60, TimeUnit.SECONDS),
                    "Not all dispatch workers became ready"
            );

            startSignal.countDown();

            for (Future<?> future : futures) {
                future.get(120, TimeUnit.SECONDS);
            }

            long elapsedMs =
                    TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - start
                    );

            System.out.println(
                    "Dispatch execution completed in " + elapsedMs + " ms"
            );

            Long activeOffers = db.sql("""
                    SELECT COUNT(*)
                    FROM delivery_offers d
                    JOIN orders o ON o.id = d.order_id
                    WHERE o.idempotency_key LIKE :prefix
                      AND d.status = 'PENDING'
                      AND d.expires_at > NOW()
                    """)
                    .param("prefix", prefix + "%")
                    .query(Long.class)
                    .single();

            Long ordersWithMultipleActiveOffers = db.sql("""
                    SELECT COUNT(*)
                    FROM (
                        SELECT d.order_id
                        FROM delivery_offers d
                        JOIN orders o ON o.id = d.order_id
                        WHERE o.idempotency_key LIKE :prefix
                          AND d.status = 'PENDING'
                          AND d.expires_at > NOW()
                        GROUP BY d.order_id
                        HAVING COUNT(*) > 1
                    ) duplicates
                    """)
                    .param("prefix", prefix + "%")
                    .query(Long.class)
                    .single();

            Long uniquelyAssignedRiders = db.sql("""
                    SELECT COUNT(DISTINCT d.rider_id)
                    FROM delivery_offers d
                    JOIN orders o ON o.id = d.order_id
                    WHERE o.idempotency_key LIKE :prefix
                      AND d.status = 'PENDING'
                      AND d.expires_at > NOW()
                    """)
                    .param("prefix", prefix + "%")
                    .query(Long.class)
                    .single();

            Long ordersWithoutExactlyOneActiveOffer = db.sql("""
                    SELECT COUNT(*)
                    FROM orders o
                    LEFT JOIN delivery_offers d
                      ON d.order_id = o.id
                     AND d.status = 'PENDING'
                     AND d.expires_at > NOW()
                    WHERE o.idempotency_key LIKE :prefix
                    GROUP BY o.id
                    HAVING COUNT(d.id) <> 1
                    """)
                    .param("prefix", prefix + "%")
                    .query(Long.class)
                    .list()
                    .stream()
                    .count();

            Long capacityViolations = db.sql("""
                    SELECT COUNT(*)
                    FROM riders r
                    JOIN users u ON u.id = r.id
                    WHERE u.email LIKE :prefix
                      AND r.active_load + (
                          SELECT COUNT(*)
                          FROM delivery_offers d
                          WHERE d.rider_id = r.id
                            AND d.status = 'PENDING'
                            AND d.expires_at > NOW()
                      ) > r.capacity
                    """)
                    .param("prefix", prefix + "%")
                    .query(Long.class)
                    .single();

            Long ridersOverCapacity = db.sql("""
                    SELECT COUNT(*)
                    FROM (
                        SELECT d.rider_id
                        FROM delivery_offers d
                        JOIN orders o ON o.id = d.order_id
                        WHERE o.idempotency_key LIKE :prefix
                          AND d.status = 'PENDING'
                          AND d.expires_at > NOW()
                        GROUP BY d.rider_id
                        HAVING COUNT(*) > 3
                    ) overloaded
                    """)
                    .param("prefix", prefix + "%")
                    .query(Long.class)
                    .single();

            System.out.println("\n========== STRESS TEST RESULTS ==========");
            System.out.println("Orders submitted: " + ORDER_COUNT);
            System.out.println("Riders created: " + RIDER_COUNT);
            System.out.println("Active offers: " + activeOffers);
            System.out.println(
                    "Orders with duplicate active offers: "
                            + ordersWithMultipleActiveOffers
            );
            System.out.println(
                    "Distinct riders assigned: " + uniquelyAssignedRiders
            );
            System.out.println(
                    "Orders without exactly one active offer: "
                            + ordersWithoutExactlyOneActiveOffer
            );
            System.out.println(
                    "Rider capacity violations: " + capacityViolations
            );
            System.out.println(
                    "Riders with more than 3 pending offers: "
                            + ridersOverCapacity
            );
            System.out.println("Execution time: " + elapsedMs + " ms");
            System.out.println("=========================================\n");

            assertEquals(
                    ORDER_COUNT, activeOffers,
                    "Every test order should receive one active offer"
            );

            assertEquals(
                    0, ordersWithMultipleActiveOffers,
                    "An order must not have duplicate active offers"
            );

            assertEquals(
                    0, ordersWithoutExactlyOneActiveOffer,
                    "Every READY order must have exactly one active offer"
            );

            assertTrue(
                    uniquelyAssignedRiders >= 100,
                    "Capacity 3 requires at least 100 distinct riders for 300 orders"
            );

            assertTrue(
                    elapsedMs <= TimeUnit.MINUTES.toMillis(2),
                    "300 orders must be dispatched within two minutes; elapsed="
                            + elapsedMs + " ms"
            );

            assertEquals(
                    0, capacityViolations,
                    "Rider capacity must never be exceeded"
            );

            assertEquals(
                    0, ridersOverCapacity,
                    "No rider should receive more than 3 pending offers"
            );

        } finally {

            executor.shutdownNow();

            // Remove only the temporary stress-test data.
            for (Long riderId : riderIds) {
                try {
                    riderLocationService.removeRiderLocation(riderId);
                } catch (Exception ignored) {
                    // Continue cleanup.
                }
            }

            db.sql("""
                    DELETE FROM delivery_offers
                    WHERE order_id IN (
                        SELECT id FROM orders
                        WHERE idempotency_key LIKE :prefix
                    )
                    """)
                    .param("prefix", prefix + "%")
                    .update();

            db.sql("""
                    DELETE FROM orders
                    WHERE idempotency_key LIKE :prefix
                    """)
                    .param("prefix", prefix + "%")
                    .update();

            db.sql("""
                    DELETE FROM riders
                    WHERE id IN (
                        SELECT id FROM users
                        WHERE email LIKE :prefix
                    )
                    """)
                    .param("prefix", prefix + "%")
                    .update();

            db.sql("""
                    DELETE FROM users
                    WHERE email LIKE :prefix
                    """)
                    .param("prefix", prefix + "%")
                    .update();

            System.out.println("Stress-test data cleanup completed.");
        }
    }
}