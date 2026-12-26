package com.tomato.live.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.tomato.live.common.ApiException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    JdbcClient db;

    @Mock
    JwtEncoder jwt;

    @Mock
    BCryptPasswordEncoder passwords;

    @Mock
    Jwt jwtToken;

    private AuthController controller;

    @BeforeEach
    void setUp() {
        controller = new AuthController(db, jwt, passwords);
    }

    @Test
    void tokenGenerationReturnsJwt() {
        when(jwt.encode(any(JwtEncoderParameters.class)))
                .thenReturn(jwtToken);

        when(jwtToken.getTokenValue())
                .thenReturn("test-jwt-token");

        String token = controller.token(10L, "CUSTOMER");

        assertEquals("test-jwt-token", token);

        verify(jwt).encode(any(JwtEncoderParameters.class));
    }

    @Test
    void restaurantRegistrationWithoutCoordinatesFails() {

        AuthController.Register request =
                new AuthController.Register(
                        "Test Restaurant",
                        "restaurant@test.com",
                        "password123",
                        "RESTAURANT",
                        null,
                        null
                );

        assertThrows(
                ApiException.class,
                () -> controller.register(request)
        );

        verifyNoInteractions(db);
        verifyNoInteractions(passwords);
        verifyNoInteractions(jwt);
    }

    @Test
    void restaurantRegistrationWithMissingLatitudeFails() {

        AuthController.Register request =
                new AuthController.Register(
                        "Test Restaurant",
                        "restaurant@test.com",
                        "password123",
                        "RESTAURANT",
                        null,
                        80.90
                );

        assertThrows(
                ApiException.class,
                () -> controller.register(request)
        );

        verifyNoInteractions(db);
    }

    @Test
    void restaurantRegistrationWithMissingLongitudeFails() {

        AuthController.Register request =
                new AuthController.Register(
                        "Test Restaurant",
                        "restaurant@test.com",
                        "password123",
                        "RESTAURANT",
                        26.84,
                        null
                );

        assertThrows(
                ApiException.class,
                () -> controller.register(request)
        );

        verifyNoInteractions(db);
    }
}