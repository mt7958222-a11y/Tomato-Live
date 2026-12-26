package com.tomato.live.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;

class ApiExceptionTest {

    @Test
    void storesStatusAndMessage() {
        ApiException exception = new ApiException(
                HttpStatus.BAD_REQUEST,
                "Invalid request"
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.status);
        assertEquals("Invalid request", exception.getMessage());
    }

    @Test
    void supportsNotFoundStatus() {
        ApiException exception = new ApiException(
                HttpStatus.NOT_FOUND,
                "Resource not found"
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.status);
        assertEquals("Resource not found", exception.getMessage());
    }

    @Test
    void isRuntimeException() {
        ApiException exception = new ApiException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Server error"
        );

        assertInstanceOf(RuntimeException.class, exception);
    }

    @Test
    void supportsNullMessage() {
        ApiException exception = new ApiException(
                HttpStatus.CONFLICT,
                null
        );

        assertNull(exception.getMessage());
        assertEquals(HttpStatus.CONFLICT, exception.status);
    }
}