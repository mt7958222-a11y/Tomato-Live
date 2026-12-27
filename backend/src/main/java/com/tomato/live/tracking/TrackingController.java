package com.tomato.live.tracking;

import com.tomato.live.common.ApiException;
import com.tomato.live.location.RiderLocationService;

import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class TrackingController {

    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final double ROAD_DISTANCE_FACTOR = 1.3;
    private static final double ASSUMED_SPEED_KMH = 20.0;

    private final JdbcClient db;
    private final RiderLocationService locations;

    public TrackingController(
            JdbcClient db,
            RiderLocationService locations
    ) {
        this.db = db;
        this.locations = locations;
    }

    @GetMapping("/{id}/tracking")
    public Map<String, Object> tracking(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable long id
    ) {
        String role = jwt.getClaimAsString("role");
        long userId = Long.parseLong(jwt.getSubject());

        if (!"CUSTOMER".equals(role) &&
                !"RIDER".equals(role) &&
                !"RESTAURANT".equals(role) &&
                !"ADMIN".equals(role)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Not authorized to view tracking"
            );
        }

        var rows = db.sql("""
                SELECT id, customer_id, restaurant_id, rider_id, status,
                       delivery_latitude, delivery_longitude
                FROM orders
                WHERE id = ?
                """)
                .param(id)
                .query()
                .listOfRows();

        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Order not found");
        }

        Map<String, Object> order = rows.get(0);

        String ownerColumn = switch (role) {
            case "CUSTOMER" -> "customer_id";
            case "RESTAURANT" -> "restaurant_id";
            case "RIDER" -> "rider_id";
            default -> null;
        };

        if (ownerColumn != null &&
                (order.get(ownerColumn) == null ||
                ((Number) order.get(ownerColumn)).longValue() != userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Order not found");
        }

        Map<String, Object> response = new HashMap<>();
        response.put("order_id", id);
        response.put("status", order.get("status"));
        response.put("rider_id", order.get("rider_id"));

        if (order.get("rider_id") == null) {
            response.put("tracking_available", false);
            response.put("message", "Waiting for rider assignment");
            response.put("rider_location", null);
            response.put("eta_minutes", null);
            return response;
        }

        long riderId = ((Number) order.get("rider_id")).longValue();

        boolean online = locations.isRiderOnline(riderId);
        Map<String, Double> position = online
                ? locations.getLocation(riderId)
                : null;

        response.put("rider_online", online);
        response.put("rider_location", position);
        response.put("tracking_available", position != null);

        if (position == null) {
            response.put("eta_minutes", null);
            response.put("message", "Rider location is currently unavailable");
            return response;
        }

        Object latitude = order.get("delivery_latitude");
        Object longitude = order.get("delivery_longitude");

        if (latitude == null || longitude == null) {
            response.put("eta_minutes", null);
            response.put("message", "Delivery destination coordinates are unavailable");
            return response;
        }

        double distance = haversineKm(
                position.get("latitude"),
                position.get("longitude"),
                ((Number) latitude).doubleValue(),
                ((Number) longitude).doubleValue()
        );

        double estimatedRoadDistance = distance * ROAD_DISTANCE_FACTOR;
        int etaMinutes = (int) Math.ceil(
                estimatedRoadDistance / ASSUMED_SPEED_KMH * 60.0
        );

        response.put("distance_km", round(distance, 2));
        response.put("eta_minutes", etaMinutes);
        response.put("eta_type", "ESTIMATE");
        response.put("message", "ETA is an estimate based on current rider location");

        return response;
    }

    static double haversineKm(
            double lat1,
            double lon1,
            double lat2,
            double lon2
    ) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);

        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);

        return 2 * EARTH_RADIUS_KM
                * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static double round(double value, int places) {
        double factor = Math.pow(10, places);
        return Math.round(value * factor) / factor;
    }
}
