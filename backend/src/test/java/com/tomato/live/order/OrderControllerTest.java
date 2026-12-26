package com.tomato.live.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

import com.tomato.live.common.ApiException;
import com.tomato.live.dispatch.DispatchRequestedEvent;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class OrderControllerTest {

    @Mock
    JdbcClient db;

    @Mock
    JdbcClient.StatementSpec statement;

    @Mock
    JdbcClient.ResultQuerySpec resultQuery;

    @Mock
    ApplicationEventPublisher eventPublisher;

    private OrderController controller;

    @BeforeEach
    void setUp() {
        controller = new OrderController(db, eventPublisher);
    }

    private Jwt jwt(String role) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("10")
                .claim("role", role)
                .build();
    }

    private void mockOrderQuery(Map<String, Object> order) {
        when(db.sql(anyString())).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
        when(resultQuery.listOfRows()).thenReturn(List.of(order));
    }

    private Map<String, Object> readyOrder() {
        return Map.of(
                "id", 1L,
                "status", "READY",
                "customer_id", 10L,
                "restaurant_id", 20L,
                "paid", true
        );
    }

    @Test
    void restaurantCannotCreateOrder() {
        var request = new OrderController.NewOrder(
                1L,
                List.of(new OrderController.Item("Pizza", 1, 20000))
        );

        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("RESTAURANT"), "key-1", request)
        );

        verifyNoInteractions(db);
    }

    @Test
    void riderCannotCreateOrder() {
        var request = new OrderController.NewOrder(
                1L,
                List.of(new OrderController.Item("Pizza", 1, 20000))
        );

        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("RIDER"), "key-1", request)
        );

        verifyNoInteractions(db);
    }

    @Test
    void blankIdempotencyKeyIsRejected() {
        var request = new OrderController.NewOrder(
                1L,
                List.of(new OrderController.Item("Pizza", 1, 20000))
        );

        assertThrows(
                ApiException.class,
                () -> controller.create(jwt("CUSTOMER"), "   ", request)
        );

        verifyNoInteractions(db);
    }

    @Test
    void excessivelyLongIdempotencyKeyIsRejected() {
        var request = new OrderController.NewOrder(
                1L,
                List.of(new OrderController.Item("Pizza", 1, 20000))
        );

        assertThrows(
                ApiException.class,
                () -> controller.create(
                        jwt("CUSTOMER"),
                        "a".repeat(201),
                        request
                )
        );

        verifyNoInteractions(db);
    }

    @Test
    void nonAdminCannotRetryDispatch() {
        assertThrows(
                ApiException.class,
                () -> controller.retryDispatch(jwt("CUSTOMER"), 1L)
        );

        assertThrows(
                ApiException.class,
                () -> controller.retryDispatch(jwt("RIDER"), 1L)
        );

        assertThrows(
                ApiException.class,
                () -> controller.retryDispatch(jwt("RESTAURANT"), 1L)
        );

        verifyNoInteractions(db);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void adminCanRetryReadyUnassignedOrder() {
        mockOrderQuery(readyOrder());

        Map<String, Object> result =
                controller.retryDispatch(jwt("ADMIN"), 1L);

        assertEquals(true, result.get("success"));
        assertEquals(1L, result.get("order_id"));
        assertEquals("Dispatch retry requested", result.get("message"));

        verify(eventPublisher).publishEvent(
                any(DispatchRequestedEvent.class)
        );
    }

    @Test
    void adminCannotRetryOrderThatIsNotReady() {
        Map<String, Object> order = Map.of(
                "id", 1L,
                "status", "PLACED",
                "customer_id", 10L,
                "restaurant_id", 20L,
                "paid", true
        );

        mockOrderQuery(order);

        assertThrows(
                ApiException.class,
                () -> controller.retryDispatch(jwt("ADMIN"), 1L)
        );

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void adminCannotRetryOrderAlreadyAssignedToRider() {
        Map<String, Object> order = Map.of(
                "id", 1L,
                "status", "READY",
                "customer_id", 10L,
                "restaurant_id", 20L,
                "rider_id", 30L,
                "paid", true
        );

        mockOrderQuery(order);

        assertThrows(
                ApiException.class,
                () -> controller.retryDispatch(jwt("ADMIN"), 1L)
        );

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void adminCannotRetryMissingOrder() {
        when(db.sql(anyString())).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
        when(resultQuery.listOfRows()).thenReturn(List.of());

        assertThrows(
                ApiException.class,
                () -> controller.retryDispatch(jwt("ADMIN"), 999L)
        );

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void customerCanListOrders() {
        List<Map<String, Object>> orders = List.of(
                Map.of(
                        "id", 1L,
                        "status", "PLACED",
                        "total", 20000L,
                        "paid", false
                )
        );

        when(db.sql(contains("customer_id = ?"))).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
        when(resultQuery.listOfRows()).thenReturn(orders);

        List<Map<String, Object>> result = controller.list(jwt("CUSTOMER"));

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).get("id"));
    }

    @Test
    void restaurantCanListOrders() {
        when(db.sql(contains("restaurant_id = ?"))).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
        when(resultQuery.listOfRows()).thenReturn(List.of());

        assertTrue(controller.list(jwt("RESTAURANT")).isEmpty());
    }

    @Test
    void riderCanListOrders() {
        when(db.sql(contains("rider_id = ?"))).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
        when(resultQuery.listOfRows()).thenReturn(List.of());

        assertTrue(controller.list(jwt("RIDER")).isEmpty());
    }

        @Test
    void unknownRoleCanListOrders() {
        when(db.sql(contains("false AND ? = 0"))).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
        when(resultQuery.listOfRows()).thenReturn(List.of());

        assertTrue(controller.list(jwt("UNKNOWN")).isEmpty());
    }
 @Test
void adminCanListOrders() {
    when(db.sql(contains("? IS NOT NULL"))).thenReturn(statement);
    when(statement.param(any())).thenReturn(statement);
    when(statement.query()).thenReturn(resultQuery);
    when(resultQuery.listOfRows()).thenReturn(List.of());

    assertTrue(controller.list(jwt("ADMIN")).isEmpty());
}   
}