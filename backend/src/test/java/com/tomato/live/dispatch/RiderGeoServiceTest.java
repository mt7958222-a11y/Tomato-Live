package com.tomato.live.dispatch;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;

import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;

@ExtendWith(MockitoExtension.class)
class RiderGeoServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private GeoOperations<String, String> geoOperations;

    private RiderGeoService service;

    @BeforeEach
    void setUp() {
        service = new RiderGeoService(redisTemplate);

        when(redisTemplate.opsForGeo()).thenReturn(geoOperations);
    }

    private GeoResults<RedisGeoCommands.GeoLocation<String>> createResults(
            String... riderIds) {

        List<GeoResult<RedisGeoCommands.GeoLocation<String>>> geoResults =
                java.util.Arrays.stream(riderIds)
                        .map(id -> new GeoResult<>(
                                new RedisGeoCommands.GeoLocation<>(
                                        id,
                                        new Point(80.9465, 26.847)
                                ),
                                new Distance(1, Metrics.KILOMETERS)
                        ))
                        .toList();

        return new GeoResults<>(geoResults);
    }

    @Test
    void returnsEmptyListWhenRedisResultsAreNull() {

        when(geoOperations.search(
                eq("riders:locations"),
                any(GeoReference.class),
                any(Distance.class),
                any(RedisGeoCommands.GeoSearchCommandArgs.class)
        )).thenReturn(null);

        List<Long> result = service.findNearbyRiders(26.847, 80.9465, 5);

        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void returnsEmptyListWhenNoNearbyRidersExist() {

        GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                createResults();

        when(geoOperations.search(
                eq("riders:locations"),
                any(GeoReference.class),
                any(Distance.class),
                any(RedisGeoCommands.GeoSearchCommandArgs.class)
        )).thenReturn(results);

        List<Long> result = service.findNearbyRiders(26.847, 80.9465, 5);

        assertTrue(result.isEmpty());
    }

    @Test
    void convertsRedisRiderIdsToLong() {

        GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                createResults("12", "34", "56");

        when(geoOperations.search(
                eq("riders:locations"),
                any(GeoReference.class),
                any(Distance.class),
                any(RedisGeoCommands.GeoSearchCommandArgs.class)
        )).thenReturn(results);

        List<Long> result = service.findNearbyRiders(26.847, 80.9465, 5);

        assertEquals(List.of(12L, 34L, 56L), result);
    }

    @Test
    void ignoresInvalidRedisRiderIds() {

        GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                createResults("12", "invalid", "34");

        when(geoOperations.search(
                eq("riders:locations"),
                any(GeoReference.class),
                any(Distance.class),
                any(RedisGeoCommands.GeoSearchCommandArgs.class)
        )).thenReturn(results);

        List<Long> result = service.findNearbyRiders(26.847, 80.9465, 5);

        assertEquals(List.of(12L, 34L), result);
    }

    @Test
    void ignoresAllInvalidRedisRiderIds() {

        GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                createResults("abc", "invalid", "xyz");

        when(geoOperations.search(
                eq("riders:locations"),
                any(GeoReference.class),
                any(Distance.class),
                any(RedisGeoCommands.GeoSearchCommandArgs.class)
        )).thenReturn(results);

        List<Long> result = service.findNearbyRiders(26.847, 80.9465, 5);

        assertTrue(result.isEmpty());
    }

    @Test
    void searchesUsingCorrectRedisKey() {

        GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                createResults("10");

        when(geoOperations.search(
                eq("riders:locations"),
                any(GeoReference.class),
                any(Distance.class),
                any(RedisGeoCommands.GeoSearchCommandArgs.class)
        )).thenReturn(results);

        service.findNearbyRiders(26.847, 80.9465, 5);

        verify(geoOperations).search(
                eq("riders:locations"),
                any(GeoReference.class),
                any(Distance.class),
                any(RedisGeoCommands.GeoSearchCommandArgs.class)
        );
    }
}