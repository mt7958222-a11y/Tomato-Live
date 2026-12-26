package com.tomato.live.auth;

import static org.junit.jupiter.api.Assertions.*;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;

class SecurityConfigTest {

    private SecurityConfig config;

    private static final String SECRET =
            "tomato-live-test-secret-key-at-least-32-characters";

    @BeforeEach
    void setUp() {
        config = new SecurityConfig();
    }

    @Test
    void keyCreatesHmacSha256SecretKey() {
        SecretKeySpec key = config.key(SECRET);

        assertNotNull(key);
        assertEquals("HmacSHA256", key.getAlgorithm());
        assertArrayEquals(SECRET.getBytes(), key.getEncoded());
    }

    @Test
    void encoderCreatesNimbusJwtEncoder() {
        SecretKeySpec key = config.key(SECRET);

        assertNotNull(config.encoder(key));
    }

    @Test
    void decoderCreatesNimbusJwtDecoder() {
        SecretKeySpec key = config.key(SECRET);

        assertNotNull(config.decoder(key));
    }

    @Test
    void generatedJwtCanBeDecoded() {
        SecretKeySpec key = config.key(SECRET);

        var encoder = config.encoder(key);
        var decoder = config.decoder(key);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject("123")
                .claim("role", "CUSTOMER")
                .build();

        var parameters = JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                claims
        );

        String token = encoder.encode(parameters).getTokenValue();

        var decoded = decoder.decode(token);

        assertEquals("123", decoded.getSubject());
        assertEquals("CUSTOMER", decoded.getClaimAsString("role"));
    }

    @Test
    void passwordsCreatesBCryptPasswordEncoder() {
        BCryptPasswordEncoder encoder = config.passwords();

        assertNotNull(encoder);
        assertTrue(encoder instanceof BCryptPasswordEncoder);
    }

    @Test
    void bcryptEncoderHashesAndMatchesPassword() {
        BCryptPasswordEncoder encoder = config.passwords();

        String rawPassword = "password123";
        String encodedPassword = encoder.encode(rawPassword);

        assertNotEquals(rawPassword, encodedPassword);
        assertTrue(encoder.matches(rawPassword, encodedPassword));
        assertFalse(encoder.matches("wrong-password", encodedPassword));
    }

    @Test
    void customOpenApiConfiguresBearerJwtAuthentication() {
        OpenAPI openAPI = config.customOpenAPI();

        assertNotNull(openAPI);
        assertNotNull(openAPI.getComponents());

        SecurityScheme scheme = openAPI.getComponents()
                .getSecuritySchemes()
                .get("bearerAuth");

        assertNotNull(scheme);
        assertEquals(SecurityScheme.Type.HTTP, scheme.getType());
        assertEquals("bearer", scheme.getScheme());
        assertEquals("JWT", scheme.getBearerFormat());

        assertNotNull(openAPI.getSecurity());
        assertFalse(openAPI.getSecurity().isEmpty());
    }
}