package com.tomato.live.location;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Map;

import com.tomato.live.common.ApiException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class RiderLocationControllerTest {

    @Mock
    private RiderLocationService locationService;

    @Mock
    private Jwt jwt;

    private RiderLocationController controller;

    @BeforeEach
    void setUp() {
        controller = new RiderLocationController(locationService);
    }

    @Test
    void updatesOwnLocationSuccessfully() {
        when(jwt.getClaimAsString("role")).thenReturn("RIDER");
        when(jwt.getSubject()).thenReturn("10");

        var request = new RiderLocationController.LocationRequest(
                26.84,
                80.94
        );

        Map<String, Object> result =
                controller.updateLocation(jwt, 10, request);

        verify(locationService).updateLocation(10, 26.84, 80.94);

        assertEquals(true, result.get("success"));
        assertEquals(10L, result.get("rider_id"));
        assertEquals(26.84, result.get("latitude"));
        assertEquals(80.94, result.get("longitude"));
        assertEquals(true, result.get("online"));
        assertEquals(
                "Rider location updated successfully",
                result.get("message")
        );
    }

    @Test
    void rejectsCustomerRole() {
        when(jwt.getClaimAsString("role")).thenReturn("CUSTOMER");

        var request = new RiderLocationController.LocationRequest(
                26.84,
                80.94
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> controller.updateLocation(jwt, 10, request)
        );

        assertEquals(
        HttpStatus.FORBIDDEN,
        (HttpStatus) ReflectionTestUtils.getField(exception, "status")
);
        assertEquals(
                "Only riders can update their location",
                exception.getMessage()
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void rejectsRestaurantRole() {
        when(jwt.getClaimAsString("role")).thenReturn("RESTAURANT");

        var request = new RiderLocationController.LocationRequest(
                26.84,
                80.94
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> controller.updateLocation(jwt, 10, request)
        );

        assertEquals(HttpStatus.FORBIDDEN, (HttpStatus) ReflectionTestUtils.getField(exception, "status"));
        verifyNoInteractions(locationService);
    }

    @Test
    void rejectsAdminRole() {
        when(jwt.getClaimAsString("role")).thenReturn("ADMIN");

        var request = new RiderLocationController.LocationRequest(
                26.84,
                80.94
        );

        assertThrows(
                ApiException.class,
                () -> controller.updateLocation(jwt, 10, request)
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void rejectsNullRole() {
        when(jwt.getClaimAsString("role")).thenReturn(null);

        var request = new RiderLocationController.LocationRequest(
                26.84,
                80.94
        );

        assertThrows(
                ApiException.class,
                () -> controller.updateLocation(jwt, 10, request)
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void rejectsUpdatingAnotherRidersLocation() {
        when(jwt.getClaimAsString("role")).thenReturn("RIDER");
        when(jwt.getSubject()).thenReturn("20");

        var request = new RiderLocationController.LocationRequest(
                26.84,
                80.94
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> controller.updateLocation(jwt, 10, request)
        );

        assertEquals(HttpStatus.FORBIDDEN, (HttpStatus) ReflectionTestUtils.getField(exception, "status"));
        assertEquals(
                "You can only update your own location",
                exception.getMessage()
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void rejectsInvalidJwtSubject() {
        when(jwt.getClaimAsString("role")).thenReturn("RIDER");
        when(jwt.getSubject()).thenReturn("invalid-id");

        var request = new RiderLocationController.LocationRequest(
                26.84,
                80.94
        );

        assertThrows(
                NumberFormatException.class,
                () -> controller.updateLocation(jwt, 10, request)
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void propagatesLocationServiceFailure() {
        when(jwt.getClaimAsString("role")).thenReturn("RIDER");
        when(jwt.getSubject()).thenReturn("10");

        var request = new RiderLocationController.LocationRequest(
                26.84,
                80.94
        );

        doThrow(new IllegalArgumentException("Invalid latitude"))
                .when(locationService)
                .updateLocation(10, 26.84, 80.94);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> controller.updateLocation(jwt, 10, request)
        );

        assertEquals("Invalid latitude", exception.getMessage());
    }
}