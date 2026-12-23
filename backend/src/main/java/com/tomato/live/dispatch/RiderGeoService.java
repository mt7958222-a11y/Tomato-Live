package com.tomato.live.dispatch;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class RiderGeoService {

    private static final String RIDER_GEO_KEY = "riders:locations";

    private final StringRedisTemplate redisTemplate;

    public RiderGeoService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public List<Long> findNearbyRiders(
            double latitude,
            double longitude,
            double radiusKm
    ) {

        GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                redisTemplate.opsForGeo().search(
                        RIDER_GEO_KEY,
                        GeoReference.fromCoordinate(longitude, latitude),
                        new Distance(radiusKm, Metrics.KILOMETERS),
                        RedisGeoCommands.GeoSearchCommandArgs
                                .newGeoSearchArgs()
                                .sortAscending()
                );

        List<Long> riderIds = new ArrayList<>();

        if (results == null) {
            return riderIds;
        }

        results.forEach(result -> {
            String riderId = result.getContent().getName();

            try {
                riderIds.add(Long.parseLong(riderId));
            } catch (NumberFormatException ignored) {
                // Ignore invalid Redis GEO members.
            }
        });

        return riderIds;
    }
}