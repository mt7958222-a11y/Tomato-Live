package com.tomato.live.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.tomato.live.common.ApiException;

import java.util.List;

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

    @Test
    void restaurantCannotCreateOrder() {
        var request = new OrderController.NewOrder(
                1L,
                List.of(new OrderController.Item("Pizza", 1, 20000))
        );

        assertThrows(
                ApiException.class,
                () -> controller.create(
                        jwt("RESTAURANT"),
                        "key-1",
                        request
                )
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
                () -> controller.create(
                        jwt("RIDER"),
                        "key-1",
                        request
                )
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
                () -> controller.create(
                        jwt("CUSTOMER"),
                        "   ",
                        request
                )
        );

        verifyNoInteractions(db);
    }

    @Test
    void excessivelyLongIdempotencyKeyIsRejected() {
        var request = new OrderController.NewOrder(
                1L,
                List.of(new OrderController.Item("Pizza", 1, 20000))
        );

        String longKey = "a".repeat(201);

        assertThrows(
                ApiException.class,
                () -> controller.create(
                        jwt("CUSTOMER"),
                        longKey,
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
}