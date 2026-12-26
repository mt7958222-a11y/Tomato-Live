package com.tomato.live.evaluation;

import com.tomato.live.auth.AuthController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EvalControllerTest {

    @Mock
    AuthController auth;

    @Mock
    BCryptPasswordEncoder passwords;

    @Mock
    JdbcClient db;

    private EvalController controller;

    @BeforeEach
void setUp() {
    controller = new EvalController(auth, passwords, db);

    lenient().when(passwords.encode("!"))
            .thenReturn("encoded-password");

    lenient().when(auth.token(anyLong(), anyString()))
            .thenReturn("test-token");
}

    @Test
    void createsAllActorTypes() {
        when(auth.createUser(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1L, 2L, 3L);

        EvalController.Actors actors = new EvalController.Actors(
                1, 1, 1,
                new EvalController.Point(26.85, 80.95),
                3
        );

        Map<String, Object> result = controller.actors(actors);

        assertEquals(3, result.size());

        List<?> riders = (List<?>) result.get("riders");
        List<?> restaurants = (List<?>) result.get("restaurants");
        List<?> customers = (List<?>) result.get("customers");

        assertEquals(1, riders.size());
        assertEquals(1, restaurants.size());
        assertEquals(1, customers.size());

        Map<?, ?> rider = (Map<?, ?>) riders.get(0);
        assertEquals(1L, rider.get("id"));
        assertEquals("test-token", rider.get("token"));
        assertEquals(3, rider.get("capacity"));

        verify(auth).createRider(1L, 3);
        verify(auth).createRestaurant(2L, 26.85, 80.95);
        verify(auth, times(3)).createUser(
                anyString(), anyString(), eq("encoded-password"), anyString()
        );
    }

    @Test
    void createsNoActorsWhenAllCountsAreZero() {
        EvalController.Actors actors = new EvalController.Actors(
                0, 0, 0,
                new EvalController.Point(26.85, 80.95),
                2
        );

        Map<String, Object> result = controller.actors(actors);

        assertTrue(((List<?>) result.get("riders")).isEmpty());
        assertTrue(((List<?>) result.get("restaurants")).isEmpty());
        assertTrue(((List<?>) result.get("customers")).isEmpty());

        verifyNoInteractions(auth);
        verifyNoInteractions(passwords);
        verifyNoInteractions(db);
    }

    @Test
    void createsOnlyRiders() {
        when(auth.createUser(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(10L);

        EvalController.Actors actors = new EvalController.Actors(
                2, 0, 0,
                new EvalController.Point(26.85, 80.95),
                4
        );

        Map<String, Object> result = controller.actors(actors);

        assertEquals(2, ((List<?>) result.get("riders")).size());
        assertTrue(((List<?>) result.get("restaurants")).isEmpty());
        assertTrue(((List<?>) result.get("customers")).isEmpty());

        verify(auth, times(2)).createRider(10L, 4);
        verify(auth, never()).createRestaurant(anyLong(), anyDouble(), anyDouble());
    }

    @Test
    void createsOnlyRestaurants() {
        when(auth.createUser(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(20L);

        EvalController.Actors actors = new EvalController.Actors(
                0, 2, 0,
                new EvalController.Point(26.85, 80.95),
                2
        );

        Map<String, Object> result = controller.actors(actors);

        assertEquals(2, ((List<?>) result.get("restaurants")).size());
        assertTrue(((List<?>) result.get("riders")).isEmpty());
        assertTrue(((List<?>) result.get("customers")).isEmpty());

        verify(auth, times(2)).createRestaurant(20L, 26.85, 80.95);
        verify(auth, never()).createRider(anyLong(), anyInt());
    }

    @Test
    void createsOnlyCustomers() {
        when(auth.createUser(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(30L);

        EvalController.Actors actors = new EvalController.Actors(
                0, 0, 2,
                new EvalController.Point(26.85, 80.95),
                2
        );

        Map<String, Object> result = controller.actors(actors);

        assertEquals(2, ((List<?>) result.get("customers")).size());
        assertTrue(((List<?>) result.get("riders")).isEmpty());
        assertTrue(((List<?>) result.get("restaurants")).isEmpty());

        verify(auth, never()).createRider(anyLong(), anyInt());
        verify(auth, never()).createRestaurant(anyLong(), anyDouble(), anyDouble());
    }

    @Test
    void propagatesActorCreationFailure() {
        when(auth.createUser(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("Database error"));

        EvalController.Actors actors = new EvalController.Actors(
                0, 0, 1,
                new EvalController.Point(26.85, 80.95),
                2
        );

        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> controller.actors(actors)
        );

        assertEquals("Database error", exception.getMessage());
    }
}