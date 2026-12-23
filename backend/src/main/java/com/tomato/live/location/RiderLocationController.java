package com.tomato.live.location;

import com.tomato.live.common.ApiException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/riders")
public class RiderLocationController {

    private final RiderLocationService locationService;

    public RiderLocationController(
            RiderLocationService locationService
    ) {
        this.locationService = locationService;
    }

    record LocationRequest(
            @NotNull
            @DecimalMin("-90.0")
            @DecimalMax("90.0")
            Double latitude,

            @NotNull
            @DecimalMin("-180.0")
            @DecimalMax("180.0")
            Double longitude
    ) {}

    @PostMapping("/{id}/location")
    public Map<String, Object> updateLocation(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable long id,
            @Valid @RequestBody LocationRequest request
    ) {

        // Only authenticated riders can update their locations.
        String role = jwt.getClaimAsString("role");

        if (!"RIDER".equals(role)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Only riders can update their location"
            );
        }

        // Riders can update only their own location.
        long authenticatedUserId = Long.parseLong(jwt.getSubject());

        if (authenticatedUserId != id) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "You can only update your own location"
            );
        }

        locationService.updateLocation(
                id,
                request.latitude(),
                request.longitude()
        );

        return Map.of(
                "success", true,
                "rider_id", id,
                "latitude", request.latitude(),
                "longitude", request.longitude(),
                "online", true,
                "message", "Rider location updated successfully"
        );
    }
}