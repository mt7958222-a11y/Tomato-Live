package com.tomato.live.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;

import com.tomato.live.common.ApiException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthControllerTest {

    @Mock
    JdbcClient db;

    @Mock
    JdbcClient.StatementSpec statement;

    @Mock
    JdbcClient.MappedQuerySpec<Long> longQuery;

    @Mock
    JdbcClient.ResultQuerySpec resultQuery;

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
            when(jwt.encode(any(JwtEncoderParameters.class)))
            .thenReturn(jwtToken);

    when(jwtToken.getTokenValue())
            .thenReturn("test-jwt-token");

        when(db.sql(anyString())).thenReturn(statement);
        when(statement.params(any(Object[].class))).thenReturn(statement);
        when(statement.param(any())).thenReturn(statement);
        when(statement.query(Long.class)).thenReturn(longQuery);
        when(statement.query()).thenReturn(resultQuery);
        when(longQuery.single()).thenReturn(10L);
    }

    @Test
    void tokenGenerationReturnsJwt() {
        var jwtToken = mock(org.springframework.security.oauth2.jwt.Jwt.class);

        when(jwt.encode(any(JwtEncoderParameters.class)))
                .thenReturn(jwtToken);

        when(jwtToken.getTokenValue()).thenReturn("test-jwt-token");

        assertEquals("test-jwt-token", controller.token(10L, "CUSTOMER"));

        verify(jwt).encode(any(JwtEncoderParameters.class));
    }

    @Test
    void restaurantRegistrationWithoutCoordinatesFails() {
        AuthController.Register request = new AuthController.Register(
                "Test Restaurant", "restaurant@test.com",
                "password123", "RESTAURANT", null, null);

        assertThrows(ApiException.class, () -> controller.register(request));

        verifyNoInteractions(db);
        verifyNoInteractions(passwords);
        verifyNoInteractions(jwt);
    }

    @Test
    void restaurantRegistrationWithMissingLatitudeFails() {
        AuthController.Register request = new AuthController.Register(
                "Test Restaurant", "restaurant@test.com",
                "password123", "RESTAURANT", null, 80.90);

        assertThrows(ApiException.class, () -> controller.register(request));
        verifyNoInteractions(db);
    }

    @Test
    void restaurantRegistrationWithMissingLongitudeFails() {
        AuthController.Register request = new AuthController.Register(
                "Test Restaurant", "restaurant@test.com",
                "password123", "RESTAURANT", 26.84, null);

        assertThrows(ApiException.class, () -> controller.register(request));
        verifyNoInteractions(db);
    }

    @Test
    void customerRegistrationSucceeds() {
        when(passwords.encode("password123")).thenReturn("hashed-password");

        AuthController.Register request = new AuthController.Register(
                "Test Customer", "customer@test.com",
                "password123", "CUSTOMER", null, null);

        Map<String, Object> result = controller.register(request);

        assertEquals(10L, result.get("id"));
        assertNotNull(result.get("token"));

        verify(db).sql(contains("insert into users"));
        verify(passwords).encode("password123");
        verify(jwt).encode(any(JwtEncoderParameters.class));
    }

    @Test
    void restaurantRegistrationCreatesRestaurantRecord() {
        when(passwords.encode("password123")).thenReturn("hashed-password");

        AuthController.Register request = new AuthController.Register(
                "Test Restaurant", "restaurant@test.com",
                "password123", "RESTAURANT", 26.84, 80.90);

        Map<String, Object> result = controller.register(request);

        assertEquals(10L, result.get("id"));

        verify(db).sql(contains("insert into restaurants"));
        verify(statement).update();
    }

    @Test
    void riderRegistrationCreatesRiderRecord() {
        when(passwords.encode("password123")).thenReturn("hashed-password");

        AuthController.Register request = new AuthController.Register(
                "Test Rider", "rider@test.com",
                "password123", "RIDER", null, null);

        Map<String, Object> result = controller.register(request);

        assertEquals(10L, result.get("id"));

        verify(db).sql(contains("insert into riders"));
        verify(statement).update();
    }

    @Test
    void duplicateEmailRegistrationThrowsConflict() {
        when(passwords.encode("password123")).thenReturn("hashed-password");

        when(longQuery.single())
                .thenThrow(new DuplicateKeyException("Duplicate email"));

        AuthController.Register request = new AuthController.Register(
                "Test Customer", "existing@test.com",
                "password123", "CUSTOMER", null, null);

        assertThrows(ApiException.class, () -> controller.register(request));
    }

    @Test
    void successfulLoginReturnsToken() {
       when(resultQuery.listOfRows()).thenReturn(List.of(
                Map.of(
                        "id", 10L,
                        "role", "CUSTOMER",
                        "password_hash", "hashed-password"
                )
        ));

        when(passwords.matches("password123", "hashed-password"))
                .thenReturn(true);

        AuthController.Login request =
                new AuthController.Login("customer@test.com", "password123");

        Map<String, Object> result = controller.login(request);

        assertEquals(10L, result.get("id"));
        assertNotNull(result.get("token"));

        verify(passwords).matches("password123", "hashed-password");
    }

    @Test
    void loginWithUnknownEmailFails() {
        when(resultQuery.listOfRows()).thenReturn(List.of());

        AuthController.Login request =
                new AuthController.Login("unknown@test.com", "password123");

        assertThrows(ApiException.class, () -> controller.login(request));

        verify(passwords, never()).matches(anyString(), anyString());
    }

    @Test
    void loginWithIncorrectPasswordFails() {
        when(resultQuery.listOfRows()).thenReturn(List.of(
                Map.of(
                        "id", 10L,
                        "role", "CUSTOMER",
                        "password_hash", "hashed-password"
                )
        ));

        when(passwords.matches("wrong-password", "hashed-password"))
                .thenReturn(false);

        AuthController.Login request =
                new AuthController.Login("customer@test.com", "wrong-password");

        assertThrows(ApiException.class, () -> controller.login(request));
    }

    @Test
    void createUserReturnsGeneratedId() {
        long id = controller.createUser(
                "Test", "test@test.com", "hash", "CUSTOMER");

        assertEquals(10L, id);

        verify(db).sql(contains("insert into users"));
        verify(statement).params("Test", "test@test.com", "hash", "CUSTOMER");
    }

    @Test
    void createRestaurantExecutesInsert() {
        controller.createRestaurant(10L, 26.84, 80.90);

        verify(db).sql(contains("insert into restaurants"));
        verify(statement).update();
    }

    @Test
    void createRiderExecutesInsert() {
        controller.createRider(10L, 2);

        verify(db).sql(contains("insert into riders"));
        verify(statement).update();
    }

    @Test
    void adminRunnerInsertsAdminWhenCredentialsProvided() throws Exception {
        var runner = controller.admin("admin@test.com", "admin-password");

        when(passwords.encode("admin-password")).thenReturn("admin-hash");

        runner.run(null);

        verify(db).sql(contains("insert into users"));
        verify(passwords).encode("admin-password");
        verify(statement).update();
    }

    @Test
    void adminRunnerSkipsInsertWhenCredentialsAreBlank() throws Exception {
        var runner = controller.admin("", "");

        runner.run(null);

        verifyNoInteractions(db);
        verify(passwords, never()).encode(anyString());
    }
    @Test
void adminRunnerSkipsInsertWhenEmailIsBlank() throws Exception {
    var runner = controller.admin("", "admin-password");

    runner.run(null);

    verifyNoInteractions(db);
    verify(passwords, never()).encode(anyString());
}

@Test
void adminRunnerSkipsInsertWhenPasswordIsBlank() throws Exception {
    var runner = controller.admin("admin@test.com", "");

    runner.run(null);

    verifyNoInteractions(db);
    verify(passwords, never()).encode(anyString());
}
}