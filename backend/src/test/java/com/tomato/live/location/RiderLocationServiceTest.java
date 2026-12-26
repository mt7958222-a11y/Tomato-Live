package com.tomato.live.location;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

@ExtendWith(MockitoExtension.class)
class RiderLocationServiceTest {

    @Mock
    StringRedisTemplate redis;

    private RiderLocationService service;

    @BeforeEach
    void setUp() {
        service = new RiderLocationService(redis);
    }

    @Test
    void rejectsInvalidRiderId() {
        assertThrows(IllegalArgumentException.class,
                () -> service.updateLocation(0, 26.84, 80.94));
        verifyNoInteractions(redis);
    }

    @Test
    void rejectsLatitudeOutsideRange() {
        assertThrows(IllegalArgumentException.class,
                () -> service.updateLocation(1, 91, 80.94));
        verifyNoInteractions(redis);
    }

    @Test
    void rejectsLongitudeOutsideRange() {
        assertThrows(IllegalArgumentException.class,
                () -> service.updateLocation(1, 26.84, 181));
        verifyNoInteractions(redis);
    }

    @Test
    void rejectsNonFiniteCoordinates() {
        assertThrows(IllegalArgumentException.class,
                () -> service.updateLocation(1, Double.NaN, 80.94));

        assertThrows(IllegalArgumentException.class,
                () -> service.updateLocation(1, 26.84, Double.POSITIVE_INFINITY));

        verifyNoInteractions(redis);
    }

    @Test
    void detectsOnlineRider() {
        when(redis.hasKey("rider:last-seen:10")).thenReturn(true);

        assertTrue(service.isRiderOnline(10));
    }

    @Test
    void detectsOfflineRider() {
        when(redis.hasKey("rider:last-seen:10")).thenReturn(false);

        assertFalse(service.isRiderOnline(10));
    }
}