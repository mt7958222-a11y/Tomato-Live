package com.tomato.live.location;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class RiderLocationService {

    private static final String RIDER_GEO_KEY = "riders:locations";
    private static final String LAST_SEEN_PREFIX = "rider:last-seen:";
    private static final Duration OFFLINE_TIMEOUT = Duration.ofSeconds(60);

    private final StringRedisTemplate redisTemplate;

    public RiderLocationService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void updateLocation(long riderId, double latitude, double longitude) {
        if (riderId <= 0) {
            throw new IllegalArgumentException("Invalid rider ID");
        }

        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("Invalid latitude");
        }

        if (!Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Invalid longitude");
        }

        redisTemplate.opsForGeo().add(
                RIDER_GEO_KEY,
                new Point(longitude, latitude),
                String.valueOf(riderId)
        );

        redisTemplate.opsForValue().set(
                LAST_SEEN_PREFIX + riderId,
                Instant.now().toString(),
                OFFLINE_TIMEOUT
        );
    }

    public Map<String, Double> getLocation(long riderId) {
        List<Point> points = redisTemplate.opsForGeo().position(
                RIDER_GEO_KEY,
                String.valueOf(riderId)
        );

        if (points == null || points.isEmpty() || points.get(0) == null) {
            return null;
        }

        Point point = points.get(0);

        return Map.of(
                "longitude", point.getX(),
                "latitude", point.getY()
        );
    }

    public boolean isRiderOnline(long riderId) {
        return Boolean.TRUE.equals(
                redisTemplate.hasKey(LAST_SEEN_PREFIX + riderId)
        );
    }

    public void removeRiderLocation(long riderId) {
        redisTemplate.opsForGeo().remove(
                RIDER_GEO_KEY,
                String.valueOf(riderId)
        );

        redisTemplate.delete(LAST_SEEN_PREFIX + riderId);
    }
}
