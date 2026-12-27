package com.tomato.live.tracking;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.tomato.live.common.ApiException;
import com.tomato.live.location.RiderLocationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TrackingControllerTest {

    @Mock
    JdbcClient db;

    @Mock
    JdbcClient.StatementSpec statement;

    @Mock
    JdbcClient.ResultQuerySpec resultQuery;

    @Mock
    RiderLocationService locations;

    private TrackingController controller;

    @BeforeEach
    void setUp() {
        controller = new TrackingController(db, locations);

        when(db.sql(anyString())).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
        when(resultQuery.listOfRows()).thenReturn(List.of());
    }

    private Jwt jwt(String role, long id) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(String.valueOf(id))
                .claim("role", role)
                .build();
    }

    private Map<String, Object> order(
            Long customer,
            Long restaurant,
            Long rider,
            String status,
            Double latitude,
            Double longitude
    ) {
        Map<String, Object> row = new HashMap<>();

        row.put("id", 100L);
        row.put("customer_id", customer);
        row.put("restaurant_id", restaurant);
        row.put("rider_id", rider);
        row.put("status", status);
        row.put("delivery_latitude", latitude);
        row.put("delivery_longitude", longitude);

        return row;
    }

    private void mockOrder(Map<String, Object> order) {
        when(resultQuery.listOfRows()).thenReturn(List.of(order));
    }

    // AUTHORIZATION

    @Test
    void customerCanTrackOwnOrder() {
        mockOrder(order(10L, 20L, 30L, "PICKED_UP", 26.85, 80.95));

        when(locations.isRiderOnline(30L)).thenReturn(false);

        Map<String, Object> result =
                controller.tracking(jwt("CUSTOMER", 10L), 100L);

        assertEquals(100L, result.get("order_id"));
        assertEquals("PICKED_UP", result.get("status"));
    }

    @Test
    void restaurantCanTrackOwnOrder() {
        mockOrder(order(10L, 20L, 30L, "READY", 26.85, 80.95));

        when(locations.isRiderOnline(30L)).thenReturn(false);

        assertDoesNotThrow(
                () -> controller.tracking(jwt("RESTAURANT", 20L), 100L)
        );
    }

    @Test
    void riderCanTrackAssignedOrder() {
        mockOrder(order(10L, 20L, 30L, "PICKED_UP", 26.85, 80.95));

        when(locations.isRiderOnline(30L)).thenReturn(false);

        assertDoesNotThrow(
                () -> controller.tracking(jwt("RIDER", 30L), 100L)
        );
    }

    @Test
    void adminCanTrackAnyOrder() {
        mockOrder(order(10L, 20L, 30L, "PICKED_UP", 26.85, 80.95));

        when(locations.isRiderOnline(30L)).thenReturn(false);

        assertDoesNotThrow(
                () -> controller.tracking(jwt("ADMIN", 999L), 100L)
        );
    }

    @Test
    void unauthorizedRoleIsRejected() {
        assertThrows(
                ApiException.class,
                () -> controller.tracking(jwt("UNKNOWN", 10L), 100L)
        );

        verifyNoInteractions(db);
    }

    @Test
    void customerCannotTrackAnotherCustomersOrder() {
        mockOrder(order(99L, 20L, 30L, "PICKED_UP", 26.85, 80.95));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> controller.tracking(jwt("CUSTOMER", 10L), 100L)
        );

        assertNotNull(exception);
    }

    @Test
    void restaurantCannotTrackAnotherRestaurantsOrder() {
        mockOrder(order(10L, 99L, 30L, "PICKED_UP", 26.85, 80.95));

        assertThrows(
                ApiException.class,
                () -> controller.tracking(jwt("RESTAURANT", 20L), 100L)
        );
    }

    @Test
    void riderCannotTrackAnotherRidersOrder() {
        mockOrder(order(10L, 20L, 99L, "PICKED_UP", 26.85, 80.95));

        assertThrows(
                ApiException.class,
                () -> controller.tracking(jwt("RIDER", 30L), 100L)
        );
    }

    @Test
    void missingOrderReturnsNotFound() {
        ApiException exception = assertThrows(
                ApiException.class,
                () -> controller.tracking(jwt("CUSTOMER", 10L), 999L)
        );

        assertNotNull(exception);
    }

    // RIDER AVAILABILITY

    @Test
    void unassignedOrderReturnsWaitingMessage() {
        mockOrder(order(10L, 20L, null, "READY", 26.85, 80.95));

        Map<String, Object> result =
                controller.tracking(jwt("CUSTOMER", 10L), 100L);

        assertEquals(false, result.get("tracking_available"));
        assertEquals("Waiting for rider assignment", result.get("message"));
        assertNull(result.get("rider_location"));
        assertNull(result.get("eta_minutes"));

        verifyNoInteractions(locations);
    }

    @Test
    void offlineRiderReturnsUnavailableLocation() {
        mockOrder(order(10L, 20L, 30L, "PICKED_UP", 26.85, 80.95));

        when(locations.isRiderOnline(30L)).thenReturn(false);

        Map<String, Object> result =
                controller.tracking(jwt("CUSTOMER", 10L), 100L);

        assertEquals(false, result.get("rider_online"));
        assertEquals(false, result.get("tracking_available"));
        assertNull(result.get("eta_minutes"));

        verify(locations, never()).getLocation(anyLong());
    }

    @Test
    void onlineRiderWithoutLocationReturnsUnavailableMessage() {
        mockOrder(order(10L, 20L, 30L, "PICKED_UP", 26.85, 80.95));

        when(locations.isRiderOnline(30L)).thenReturn(true);
        when(locations.getLocation(30L)).thenReturn(null);

        Map<String, Object> result =
                controller.tracking(jwt("CUSTOMER", 10L), 100L);

        assertEquals(true, result.get("rider_online"));
        assertEquals(false, result.get("tracking_available"));
        assertNull(result.get("eta_minutes"));

        assertEquals(
                "Rider location is currently unavailable",
                result.get("message")
        );
    }

    @Test
    void missingDestinationCoordinatesReturnsNoEta() {
        mockOrder(order(10L, 20L, 30L, "PICKED_UP", null, null));

        when(locations.isRiderOnline(30L)).thenReturn(true);

        when(locations.getLocation(30L)).thenReturn(
                Map.of(
                        "latitude", 26.85,
                        "longitude", 80.95
                )
        );

        Map<String, Object> result =
                controller.tracking(jwt("CUSTOMER", 10L), 100L);

        assertNull(result.get("eta_minutes"));

        assertEquals(
                "Delivery destination coordinates are unavailable",
                result.get("message")
        );
    }

    // DISTANCE AND ETA

    @Test
    void calculatesDistanceAndEtaForOnlineRider() {
        mockOrder(order(
                10L,
                20L,
                30L,
                "PICKED_UP",
                26.85,
                80.95
        ));

        when(locations.isRiderOnline(30L)).thenReturn(true);

        when(locations.getLocation(30L)).thenReturn(
                Map.of(
                        "latitude", 26.84,
                        "longitude", 80.94
                )
        );

        Map<String, Object> result =
                controller.tracking(jwt("CUSTOMER", 10L), 100L);

        assertEquals(true, result.get("tracking_available"));
        assertNotNull(result.get("distance_km"));
        assertNotNull(result.get("eta_minutes"));

        assertEquals("ESTIMATE", result.get("eta_type"));

        assertTrue(
                ((Number) result.get("distance_km")).doubleValue() > 0
        );

        assertTrue(
                ((Number) result.get("eta_minutes")).intValue() > 0
        );

        assertEquals(
                "ETA is an estimate based on current rider location",
                result.get("message")
        );
    }

    @Test
    void calculatesZeroDistanceForSameCoordinates() {
        double distance = TrackingController.haversineKm(
                26.85,
                80.95,
                26.85,
                80.95
        );

        assertEquals(0.0, distance, 0.000001);
    }

    @Test
    void calculatesPositiveDistanceBetweenCoordinates() {
        double distance = TrackingController.haversineKm(
                26.85,
                80.95,
                26.86,
                80.96
        );

        assertTrue(distance > 0);
    }

    @Test
    void roundsDistanceToTwoDecimalPlaces() {
        mockOrder(order(
                10L,
                20L,
                30L,
                "PICKED_UP",
                26.85,
                80.95
        ));

        when(locations.isRiderOnline(30L)).thenReturn(true);

        when(locations.getLocation(30L)).thenReturn(
                Map.of(
                        "latitude", 26.84,
                        "longitude", 80.94
                )
        );

        Map<String, Object> result =
                controller.tracking(jwt("CUSTOMER", 10L), 100L);

        double distance = ((Number) result.get("distance_km")).doubleValue();

        assertEquals(distance, Math.round(distance * 100.0) / 100.0);
    }
    @Test
    void customerCannotTrackOrderWithNullCustomerId() {
        mockOrder(order(null, 20L, 30L, "PICKED_UP", 26.85, 80.95));

        assertThrows(
                ApiException.class,
                () -> controller.tracking(jwt("CUSTOMER", 10L), 100L)
        );

        verifyNoInteractions(locations);
    }

    @Test
    void missingLongitudeReturnsNoEta() {
        mockOrder(order(10L, 20L, 30L, "PICKED_UP", 26.85, null));

        when(locations.isRiderOnline(30L)).thenReturn(true);
        when(locations.getLocation(30L)).thenReturn(
                Map.of("latitude", 26.84, "longitude", 80.94)
        );

        Map<String, Object> result =
                controller.tracking(jwt("CUSTOMER", 10L), 100L);

        assertNull(result.get("eta_minutes"));
        assertEquals(
                "Delivery destination coordinates are unavailable",
                result.get("message")
        );
    }
}
