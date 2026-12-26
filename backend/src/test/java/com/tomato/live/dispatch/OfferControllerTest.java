package com.tomato.live.dispatch;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.lang.reflect.Constructor;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;
import java.sql.ResultSet;
import java.sql.SQLException;

import com.tomato.live.common.ApiException;

@ExtendWith(MockitoExtension.class)
class OfferControllerTest {

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private JdbcClient db;

    private OfferController controller;

    private static final long ORDER_ID = 10L;
    private static final long RIDER_ID = 20L;

    @BeforeEach
    void setUp() {
        controller = new OfferController(db);
    }

    private Jwt riderJwt() {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(String.valueOf(RIDER_ID))
                .claim("role", "RIDER")
                .build();
    }

    private Jwt jwtWithRole(String role) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(String.valueOf(RIDER_ID))
                .claim("role", role)
                .build();
    }

    private Jwt invalidRiderJwt() {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("invalid-id")
                .claim("role", "RIDER")
                .build();
    }

    private ApiException assertApiException(
            HttpStatus expected,
            Runnable action) {

        ApiException exception =
                assertThrows(ApiException.class, action::run);

        assertEquals(
                expected,
                ReflectionTestUtils.getField(exception, "status")
        );

        return exception;
    }

    private Object createRiderInfo(int capacity, int activeLoad)
            throws Exception {

        Class<?> riderInfoClass = Class.forName(
                "com.tomato.live.dispatch.OfferController$RiderInfo"
        );

        Constructor<?> constructor =
                riderInfoClass.getDeclaredConstructor(
                        long.class,
                        int.class,
                        int.class
                );

        constructor.setAccessible(true);

        return constructor.newInstance(
                RIDER_ID,
                capacity,
                activeLoad
        );
    }

    private void mockAvailableOrder() {
        when(db.sql(contains("FROM orders"))
                .param("orderId", ORDER_ID)
                .query(Long.class)
                .optional())
                .thenReturn(Optional.of(ORDER_ID));
    }

    private void mockMissingOrder() {
        when(db.sql(contains("FROM orders"))
                .param("orderId", ORDER_ID)
                .query(Long.class)
                .optional())
                .thenReturn(Optional.empty());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void mockAvailableRider(int capacity, int activeLoad)
            throws Exception {

        Object riderInfo = createRiderInfo(capacity, activeLoad);

        when(db.sql(contains("FROM riders"))
                .param("riderId", RIDER_ID)
                .query(any(RowMapper.class))
                .optional())
                .thenReturn(Optional.of(riderInfo));
    }

    private void mockMissingRider() {
        when(db.sql(contains("FROM riders"))
                .param("riderId", RIDER_ID)
                .query(any(RowMapper.class))
                .optional())
                .thenReturn(Optional.empty());
    }

    private void mockActiveOffer() {
        when(db.sql(contains("UPDATE delivery_offers"))
                .param("orderId", ORDER_ID)
                .param("riderId", RIDER_ID)
                .update())
                .thenReturn(1);
    }

    private void mockNoActiveOffer() {
        when(db.sql(contains("UPDATE delivery_offers"))
                .param("orderId", ORDER_ID)
                .param("riderId", RIDER_ID)
                .update())
                .thenReturn(0);
    }

    // ACCEPT TESTS

    @Test
    void acceptsOfferSuccessfully() throws Exception {

        mockAvailableOrder();
        mockAvailableRider(3, 1);
        mockActiveOffer();

        when(db.sql(contains("UPDATE riders"))
                .param("riderId", RIDER_ID)
                .update())
                .thenReturn(1);

        when(db.sql(contains("UPDATE orders"))
                .param("riderId", RIDER_ID)
                .param("orderId", ORDER_ID)
                .update())
                .thenReturn(1);

        Map<String, Object> result =
                controller.accept(riderJwt(), ORDER_ID);

        assertEquals(true, result.get("success"));
        assertEquals(ORDER_ID, result.get("order_id"));
        assertEquals(RIDER_ID, result.get("rider_id"));
        assertEquals("Delivery offer accepted", result.get("message"));
    }

    @Test
void riderInfoRowMapperMapsAllColumns() throws SQLException {

    ResultSet rs = mock(ResultSet.class);

    when(rs.getLong("id")).thenReturn(RIDER_ID);
    when(rs.getInt("capacity")).thenReturn(3);
    when(rs.getInt("active_load")).thenReturn(1);

    OfferController.RiderInfo result =
            OfferController.riderInfoRowMapper().mapRow(rs, 0);

    assertNotNull(result);
    assertEquals(RIDER_ID, result.id());
    assertEquals(3, result.capacity());
    assertEquals(1, result.activeLoad());
}

    @Test
    void acceptFailsWhenOrderIsUnavailable() {

        mockMissingOrder();

        ApiException exception = assertApiException(
                HttpStatus.CONFLICT,
                () -> controller.accept(riderJwt(), ORDER_ID)
        );

        assertEquals("Order is not available", exception.getMessage());
    }

    @Test
    void acceptFailsWhenRiderDoesNotExist() {

        mockAvailableOrder();
        mockMissingRider();

        ApiException exception = assertApiException(
                HttpStatus.NOT_FOUND,
                () -> controller.accept(riderJwt(), ORDER_ID)
        );

        assertEquals("Rider not found", exception.getMessage());
    }

    @Test
    void acceptFailsWhenRiderIsAtCapacity() throws Exception {

        mockAvailableOrder();
        mockAvailableRider(2, 2);

        ApiException exception = assertApiException(
                HttpStatus.CONFLICT,
                () -> controller.accept(riderJwt(), ORDER_ID)
        );

        assertEquals("Rider is at capacity", exception.getMessage());
    }

    @Test
    void acceptFailsWhenNoActiveOfferExists() throws Exception {

        mockAvailableOrder();
        mockAvailableRider(3, 1);
        mockNoActiveOffer();

        ApiException exception = assertApiException(
                HttpStatus.CONFLICT,
                () -> controller.accept(riderJwt(), ORDER_ID)
        );

        assertEquals("No active offer", exception.getMessage());
    }

    @Test
    void acceptFailsWhenRiderCapacityUpdateFails() throws Exception {

        mockAvailableOrder();
        mockAvailableRider(3, 1);
        mockActiveOffer();

        when(db.sql(contains("UPDATE riders"))
                .param("riderId", RIDER_ID)
                .update())
                .thenReturn(0);

        ApiException exception = assertApiException(
                HttpStatus.CONFLICT,
                () -> controller.accept(riderJwt(), ORDER_ID)
        );

        assertEquals("Rider is at capacity", exception.getMessage());
    }

    @Test
    void acceptFailsWhenOrderAssignmentFails() throws Exception {

        mockAvailableOrder();
        mockAvailableRider(3, 1);
        mockActiveOffer();

        when(db.sql(contains("UPDATE riders"))
                .param("riderId", RIDER_ID)
                .update())
                .thenReturn(1);

        when(db.sql(contains("UPDATE orders"))
                .param("riderId", RIDER_ID)
                .param("orderId", ORDER_ID)
                .update())
                .thenReturn(0);

        ApiException exception = assertApiException(
                HttpStatus.CONFLICT,
                () -> controller.accept(riderJwt(), ORDER_ID)
        );

        assertEquals("Order assignment failed", exception.getMessage());
    }

    // REJECT TESTS

    @Test
    void rejectsOfferSuccessfully() {

        mockAvailableOrder();
        mockActiveOffer();

        Map<String, Object> result =
                controller.reject(riderJwt(), ORDER_ID);

        assertEquals(true, result.get("success"));
        assertEquals(ORDER_ID, result.get("order_id"));
        assertEquals(RIDER_ID, result.get("rider_id"));
        assertEquals("Delivery offer rejected", result.get("message"));
    }

    @Test
    void rejectFailsWhenOrderIsUnavailable() {

        mockMissingOrder();

        ApiException exception = assertApiException(
                HttpStatus.CONFLICT,
                () -> controller.reject(riderJwt(), ORDER_ID)
        );

        assertEquals("Order is not available", exception.getMessage());
    }

    @Test
    void rejectFailsWhenNoActiveOfferExists() {

        mockAvailableOrder();
        mockNoActiveOffer();

        ApiException exception = assertApiException(
                HttpStatus.CONFLICT,
                () -> controller.reject(riderJwt(), ORDER_ID)
        );

        assertEquals(
                "No active offer to reject",
                exception.getMessage()
        );
    }

    // AUTHENTICATION TESTS

    @Test
    void acceptRejectsNullJwt() {

        ApiException exception = assertApiException(
                HttpStatus.FORBIDDEN,
                () -> controller.accept(null, ORDER_ID)
        );

        assertEquals("Riders only", exception.getMessage());
    }

    @Test
    void rejectRejectsNullJwt() {

        ApiException exception = assertApiException(
                HttpStatus.FORBIDDEN,
                () -> controller.reject(null, ORDER_ID)
        );

        assertEquals("Riders only", exception.getMessage());
    }

    @Test
    void acceptRejectsNonRiderRole() {

        ApiException exception = assertApiException(
                HttpStatus.FORBIDDEN,
                () -> controller.accept(
                        jwtWithRole("CUSTOMER"),
                        ORDER_ID
                )
        );

        assertEquals("Riders only", exception.getMessage());
    }

    @Test
    void rejectRejectsNonRiderRole() {

        ApiException exception = assertApiException(
                HttpStatus.FORBIDDEN,
                () -> controller.reject(
                        jwtWithRole("ADMIN"),
                        ORDER_ID
                )
        );

        assertEquals("Riders only", exception.getMessage());
    }

    @Test
    void acceptRejectsInvalidRiderIdentity() {

        ApiException exception = assertApiException(
                HttpStatus.UNAUTHORIZED,
                () -> controller.accept(invalidRiderJwt(), ORDER_ID)
        );

        assertEquals("Invalid rider identity", exception.getMessage());
    }

    @Test
    void rejectRejectsInvalidRiderIdentity() {

        ApiException exception = assertApiException(
                HttpStatus.UNAUTHORIZED,
                () -> controller.reject(invalidRiderJwt(), ORDER_ID)
        );

        assertEquals("Invalid rider identity", exception.getMessage());
    }

    @Test
    void acceptRejectsMissingRiderSubject() {

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .claim("role", "RIDER")
                .build();

        ApiException exception = assertApiException(
                HttpStatus.UNAUTHORIZED,
                () -> controller.accept(jwt, ORDER_ID)
        );

        assertEquals("Invalid rider identity", exception.getMessage());
    }

    @Test
    void rejectRejectsMissingRiderSubject() {

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .claim("role", "RIDER")
                .build();

        ApiException exception = assertApiException(
                HttpStatus.UNAUTHORIZED,
                () -> controller.reject(jwt, ORDER_ID)
        );

        assertEquals("Invalid rider identity", exception.getMessage());
    }
}