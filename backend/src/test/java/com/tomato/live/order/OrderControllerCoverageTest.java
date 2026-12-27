package com.tomato.live.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.tomato.live.common.ApiException;
import com.tomato.live.dispatch.DispatchRequestedEvent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderControllerCoverageTest {

    @Mock JdbcClient db;
    @Mock JdbcClient.StatementSpec statement;
    @Mock JdbcClient.MappedQuerySpec<Long> longQuery;
    @Mock JdbcClient.ResultQuerySpec resultQuery;
    @Mock ApplicationEventPublisher eventPublisher;

    private OrderController controller;

    @BeforeEach
    void setUp() {
        controller = new OrderController(db, eventPublisher);

        when(db.sql(anyString())).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.params(any(Object[].class))).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
        when(statement.query(Long.class)).thenReturn(longQuery);
        when(longQuery.single()).thenReturn(1L);
        when(longQuery.optional()).thenReturn(Optional.of(100L));
        when(resultQuery.listOfRows()).thenReturn(List.of());

        when(resultQuery.singleRow()).thenReturn(
                Map.of(
                        "id", 100L,
                        "status", "PLACED",
                        "total", 200L,
                        "restaurant_id", 20L,
                        "rider_id", 30L,
                        "paid", true
                )
        );
    }

    private Jwt jwt(String role) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("10")
                .claim("role", role)
                .build();
    }

    private OrderController.NewOrder request() {
        return new OrderController.NewOrder(
                20L,
                List.of(
                        new OrderController.Item("Pizza", 2, 100),
                        new OrderController.Item("Burger", 1, 200)
                )
        );
    }

    private Map<String, Object> order(
            String status,
            Long customer,
            Long restaurant,
            Long rider,
            boolean paid
    ) {
        Map<String, Object> result = new HashMap<>();

        result.put("id", 100L);
        result.put("status", status);
        result.put("customer_id", customer);
        result.put("restaurant_id", restaurant);
        result.put("rider_id", rider);
        result.put("paid", paid);

        return result;
    }

    private void mockAuthorizedOrder(Map<String, Object> order) {
        when(resultQuery.listOfRows()).thenReturn(List.of(order));
    }

    // CREATE ORDER

    @Test
    void customerSuccessfullyCreatesOrder() throws Exception {
        when(longQuery.single()).thenReturn(1L);

        Map<String, Object> result =
                controller.create(jwt("CUSTOMER"), "key-100", request());

        assertEquals(100L, result.get("id"));

        verify(db).sql(contains("INSERT INTO orders"));

        verify(db, times(2)).sql(contains("INSERT INTO order_items"));
    }

    @Test
    void unknownRestaurantIsRejected() throws Exception {
        when(longQuery.single()).thenReturn(0L);

        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("CUSTOMER"), "key-101", request())
        );
    }

    @Test
    void adminCannotCreateOrder() {
        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("ADMIN"), "key-102", request())
        );

        verifyNoInteractions(db);
    }

    @Test
    void customerOrderCreationUsesCorrectTotal() throws Exception {
        when(longQuery.single()).thenReturn(1L);

        controller.create(jwt("CUSTOMER"), "key-103", request());

        verify(statement, atLeastOnce()).params(
                eq(10L),
                eq(20L),
                eq(400L),
                eq("key-103"),
                anyString(),
                isNull(),
                isNull()
        );
    }

    @Test
    void duplicateRequestWithSameBodyReturnsExistingOrder() throws Exception {
        when(longQuery.single()).thenReturn(1L);
        when(longQuery.optional()).thenReturn(Optional.empty());

        Map<String, Object> previous = Map.of(
                "id", 55L,
                "request_hash", requestHash(request())
        );

        when(resultQuery.singleRow()).thenReturn(
                previous,
                Map.of(
                        "id", 55L,
                        "status", "PLACED",
                        "total", 400L,
                        "restaurant_id", 20L,
                        "rider_id", 30L,
                        "paid", false
                )
        );

        Map<String, Object> result =
                controller.create(jwt("CUSTOMER"), "key-104", request());

        assertEquals(55L, result.get("id"));
    }

    private String requestHash(OrderController.NewOrder request)
            throws Exception {

        return java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256")
                        .digest(request.toString().getBytes())
        );
    }

    @Test
    void duplicateKeyWithDifferentBodyIsRejected() throws Exception {
        when(longQuery.single()).thenReturn(1L);
        when(longQuery.optional()).thenReturn(Optional.empty());

        when(resultQuery.singleRow()).thenReturn(
                Map.of(
                        "id", 55L,
                        "request_hash", "different-hash"
                )
        );

        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("CUSTOMER"), "key-105", request())
        );
    }

    // GET ORDER

    @Test
    void customerCanGetOwnOrder() {
        mockAuthorizedOrder(order("PLACED", 10L, 20L, 30L, true));

        Map<String, Object> result =
                controller.get(jwt("CUSTOMER"), 100L);

        assertEquals(100L, result.get("id"));
    }

    @Test
    void restaurantCanGetOwnOrder() {
        mockAuthorizedOrder(order("PLACED", 10L, 10L, 30L, true));

        assertDoesNotThrow(
                () -> controller.get(jwt("RESTAURANT"), 100L)
        );
    }

    @Test
    void riderCanGetAssignedOrder() {
        mockAuthorizedOrder(order("PLACED", 10L, 20L, 10L, true));

        assertDoesNotThrow(
                () -> controller.get(jwt("RIDER"), 100L)
        );
    }

    @Test
    void adminCanGetAnyOrder() {
        mockAuthorizedOrder(order("PLACED", 10L, 20L, 30L, true));

        assertDoesNotThrow(
                () -> controller.get(jwt("ADMIN"), 100L)
        );
    }

    @Test
    void customerCannotGetAnotherCustomersOrder() {
        mockAuthorizedOrder(order("PLACED", 99L, 20L, 30L, true));

        assertThrows(
                ApiException.class,
                () -> controller.get(jwt("CUSTOMER"), 100L)
        );
    }

    @Test
    void restaurantCannotGetAnotherRestaurantsOrder() {
        mockAuthorizedOrder(order("PLACED", 10L, 99L, 30L, true));

        assertThrows(
                ApiException.class,
                () -> controller.get(jwt("RESTAURANT"), 100L)
        );
    }

    @Test
    void riderCannotGetUnassignedOrder() {
        mockAuthorizedOrder(order("PLACED", 10L, 20L, 99L, true));

        assertThrows(
                ApiException.class,
                () -> controller.get(jwt("RIDER"), 100L)
        );
    }

    @Test
    void missingOrderCannotBeAccessed() {
        when(resultQuery.listOfRows()).thenReturn(List.of());

        assertThrows(
                ApiException.class,
                () -> controller.get(jwt("CUSTOMER"), 999L)
        );
    }

    // STATUS CHANGES

    @Test
    void restaurantCanAcceptPaidOrder() {
        mockAuthorizedOrder(order("PLACED", 10L, 10L, 30L, true));

        Map<String, Object> result = controller.status(
                jwt("RESTAURANT"),
                100L,
                new OrderController.Change(OrderStatus.ACCEPTED)
        );

        assertEquals(100L, result.get("id"));

        verify(db).sql(contains("UPDATE orders SET status"));
    }

    @Test
    void restaurantCanMarkOrderReady() {
        mockAuthorizedOrder(order("ACCEPTED", 10L, 10L, 30L, true));

        controller.status(
                jwt("RESTAURANT"),
                100L,
                new OrderController.Change(OrderStatus.READY)
        );

        verify(eventPublisher).publishEvent(
                any(DispatchRequestedEvent.class)
        );
    }

    @Test
    void riderCanPickUpReadyOrder() {
        mockAuthorizedOrder(order("READY", 10L, 20L, 10L, true));

        assertDoesNotThrow(() -> controller.status(
                jwt("RIDER"),
                100L,
                new OrderController.Change(OrderStatus.PICKED_UP)
        ));
    }

    @Test
    void riderCanDeliverPickedUpOrder() {
        mockAuthorizedOrder(order("PICKED_UP", 10L, 20L, 10L, true));

        assertDoesNotThrow(() -> controller.status(
                jwt("RIDER"),
                100L,
                new OrderController.Change(OrderStatus.DELIVERED)
        ));

        verify(db).sql(contains("UPDATE riders"));
    }

    @Test
    void customerCanCancelPlacedOrder() {
        mockAuthorizedOrder(order("PLACED", 10L, 20L, 30L, true));

        assertDoesNotThrow(() -> controller.status(
                jwt("CUSTOMER"),
                100L,
                new OrderController.Change(OrderStatus.CANCELLED)
        ));

        verify(db).sql(contains("UPDATE riders"));
    }

    @Test
    void restaurantCanCancelReadyOrder() {
        mockAuthorizedOrder(order("READY", 10L, 10L, 30L, true));

        assertDoesNotThrow(() -> controller.status(
                jwt("RESTAURANT"),
                100L,
                new OrderController.Change(OrderStatus.CANCELLED)
        ));
    }

    @Test
    void adminCanCancelReadyOrder() {
        mockAuthorizedOrder(order("READY", 10L, 20L, 30L, true));

        assertDoesNotThrow(() -> controller.status(
                jwt("ADMIN"),
                100L,
                new OrderController.Change(OrderStatus.CANCELLED)
        ));
    }

    @Test
    void unpaidOrderCannotBeAccepted() {
        mockAuthorizedOrder(order("PLACED", 10L, 10L, 30L, false));

        assertThrows(
                ApiException.class,
                () -> controller.status(
                        jwt("RESTAURANT"),
                        100L,
                        new OrderController.Change(OrderStatus.ACCEPTED)
                )
        );
    }

    @Test
    void invalidStatusTransitionIsRejected() {
        mockAuthorizedOrder(order("PLACED", 10L, 10L, 30L, true));

        assertThrows(
                ApiException.class,
                () -> controller.status(
                        jwt("RESTAURANT"),
                        100L,
                        new OrderController.Change(OrderStatus.DELIVERED)
                )
        );
    }

    @Test
    void unauthorizedUserCannotChangeOrderStatus() {
        mockAuthorizedOrder(order("PLACED", 99L, 20L, 30L, true));

        assertThrows(
                ApiException.class,
                () -> controller.status(
                        jwt("CUSTOMER"),
                        100L,
                        new OrderController.Change(OrderStatus.CANCELLED)
                )
        );
    }

    @Test
    void missingOrderCannotChangeStatus() {
        when(resultQuery.listOfRows()).thenReturn(List.of());

        assertThrows(
                ApiException.class,
                () -> controller.status(
                        jwt("CUSTOMER"),
                        999L,
                        new OrderController.Change(OrderStatus.CANCELLED)
                )
        );
    }

    @Test
    void riderCapacityIsNotReleasedWhenOrderHasNoRider() {
        mockAuthorizedOrder(order("READY", 10L, 20L, null, true));

        assertDoesNotThrow(() -> controller.status(
                jwt("ADMIN"),
                100L,
                new OrderController.Change(OrderStatus.CANCELLED)
        ));

        verify(db, never()).sql(contains("UPDATE riders"));
    }

    @Test
    void readyTransitionPublishesDispatchEventOnlyOnce() {
        mockAuthorizedOrder(order("ACCEPTED", 10L, 10L, 30L, true));

        controller.status(
                jwt("RESTAURANT"),
                100L,
                new OrderController.Change(OrderStatus.READY)
        );

        verify(eventPublisher, times(1)).publishEvent(
                any(DispatchRequestedEvent.class)
        );
    }
    @Test
    void orderWithLatitudeButMissingLongitudeIsRejected() {
        var invalidOrder = new OrderController.NewOrder(
                20L,
                List.of(new OrderController.Item("Pizza", 1, 100)),
                26.85,
                null
        );

        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("CUSTOMER"), "key-coordinate", invalidOrder)
        );

        verifyNoInteractions(db);
    }

    @Test
    void blankIdempotencyKeyIsRejected() {
        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("CUSTOMER"), "   ", request())
        );

        verifyNoInteractions(db);
    }

    @Test
    void idempotencyKeyLongerThan200CharactersIsRejected() {
        String longKey = "k".repeat(201);

        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("CUSTOMER"), longKey, request())
        );

        verifyNoInteractions(db);
    }
    @Test
    void orderWithLongitudeButMissingLatitudeIsRejected() {
        var invalidOrder = new OrderController.NewOrder(
                20L,
                List.of(new OrderController.Item("Pizza", 1, 100)),
                null,
                80.95
        );

        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("CUSTOMER"), "key-coordinate-reverse", invalidOrder)
        );

        verifyNoInteractions(db);
    }
}
