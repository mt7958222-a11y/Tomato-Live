package com.tomato.live.location;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class RiderLocationServiceTest {

    @Mock
    StringRedisTemplate redis;

    @Mock
    GeoOperations<String, String> geoOperations;

    @Mock
    ValueOperations<String, String> valueOperations;

    private RiderLocationService service;

    @BeforeEach
    void setUp() {
        service = new RiderLocationService(redis);
    }

    @Test
    void updatesLocationInRedis() {
        when(redis.opsForGeo()).thenReturn(geoOperations);
        when(redis.opsForValue()).thenReturn(valueOperations);

        service.updateLocation(10, 26.84, 80.94);

        ArgumentCaptor<Point> pointCaptor =
                ArgumentCaptor.forClass(Point.class);

        verify(geoOperations).add(
                eq("riders:locations"),
                pointCaptor.capture(),
                eq("10")
        );

        assertEquals(80.94, pointCaptor.getValue().getX(), 0.000001);
        assertEquals(26.84, pointCaptor.getValue().getY(), 0.000001);

        ArgumentCaptor<String> timestampCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(valueOperations).set(
                eq("rider:last-seen:10"),
                timestampCaptor.capture(),
                eq(Duration.ofSeconds(60))
        );

        assertDoesNotThrow(
                () -> Instant.parse(timestampCaptor.getValue())
        );
    }

    @Test
    void acceptsBoundaryCoordinates() {
        when(redis.opsForGeo()).thenReturn(geoOperations);
        when(redis.opsForValue()).thenReturn(valueOperations);

        assertDoesNotThrow(
                () -> service.updateLocation(1, 90, 180)
        );

        verify(geoOperations).add(
                eq("riders:locations"),
                any(Point.class),
                eq("1")
        );
    }

    @Test
    void rejectsInvalidRiderId() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(0, 26.84, 80.94)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(-1, 26.84, 80.94)
        );

        verifyNoInteractions(redis);
    }

    @Test
    void rejectsLatitudeOutsideRange() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(1, 91, 80.94)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(1, -91, 80.94)
        );

        verifyNoInteractions(redis);
    }

    @Test
    void rejectsLongitudeOutsideRange() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(1, 26.84, 181)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(1, 26.84, -181)
        );

        verifyNoInteractions(redis);
    }

    @Test
    void rejectsNonFiniteCoordinates() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(1, Double.NaN, 80.94)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(1, 26.84, Double.POSITIVE_INFINITY)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(1, 26.84, Double.NEGATIVE_INFINITY)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.updateLocation(1, Double.NEGATIVE_INFINITY, 80.94)
        );

        verifyNoInteractions(redis);
    }

    @Test
    void getLocationReturnsNullWhenRedisReturnsNull() {
        when(redis.opsForGeo()).thenReturn(geoOperations);
        when(geoOperations.position("riders:locations", "10")).thenReturn(null);
        assertNull(service.getLocation(10));
    }

    @Test
    void getLocationReturnsNullWhenRedisReturnsEmptyList() {
        when(redis.opsForGeo()).thenReturn(geoOperations);
        when(geoOperations.position("riders:locations", "10"))
                .thenReturn(java.util.Collections.emptyList());
        assertNull(service.getLocation(10));
    }

    @Test
    void getLocationReturnsNullWhenFirstPositionIsNull() {
        when(redis.opsForGeo()).thenReturn(geoOperations);
        when(geoOperations.position("riders:locations", "10"))
                .thenReturn(java.util.Arrays.asList((Point) null));
        assertNull(service.getLocation(10));
    }

    @Test
    void getLocationReturnsCoordinatesWhenPositionExists() {
        when(redis.opsForGeo()).thenReturn(geoOperations);
        when(geoOperations.position("riders:locations", "10"))
                .thenReturn(java.util.List.of(new Point(80.94, 26.84)));

        var result = service.getLocation(10);

        assertNotNull(result);
        assertEquals(80.94, result.get("longitude"), 0.000001);
        assertEquals(26.84, result.get("latitude"), 0.000001);
    }

    @Test
    void detectsOnlineRider() {
        when(redis.hasKey("rider:last-seen:10")).thenReturn(true);

        assertTrue(service.isRiderOnline(10));

        verify(redis).hasKey("rider:last-seen:10");
    }

    @Test
    void detectsOfflineRider() {
        when(redis.hasKey("rider:last-seen:10")).thenReturn(false);

        assertFalse(service.isRiderOnline(10));

        verify(redis).hasKey("rider:last-seen:10");
    }

    @Test
    void treatsNullRedisResponseAsOffline() {
        when(redis.hasKey("rider:last-seen:10")).thenReturn(null);

        assertFalse(service.isRiderOnline(10));
    }

    @Test
    void removesRiderLocationAndLastSeen() {
        when(redis.opsForGeo()).thenReturn(geoOperations);

        service.removeRiderLocation(10);

        verify(geoOperations).remove(
                "riders:locations",
                "10"
        );

        verify(redis).delete("rider:last-seen:10");
    }
}