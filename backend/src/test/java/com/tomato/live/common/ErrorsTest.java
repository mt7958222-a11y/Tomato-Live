package com.tomato.live.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ErrorsTest {

    private final Errors errors = new Errors();

    @Test
    void createsStandardErrorBody() {
        Map<String, Object> result =
                Errors.body(HttpStatus.BAD_REQUEST, "Invalid request");

        assertEquals(
                Map.of(
                        "error",
                        Map.of(
                                "code", "BAD_REQUEST",
                                "message", "Invalid request"
                        )
                ),
                result
        );
    }

    @Test
    void createsNotFoundErrorBody() {
        Map<String, Object> result =
                Errors.body(HttpStatus.NOT_FOUND, "Not found");

        Map<?, ?> error = (Map<?, ?>) result.get("error");

        assertEquals("NOT_FOUND", error.get("code"));
        assertEquals("Not found", error.get("message"));
    }

    @Test
    void handlesApiException() {
        ApiException exception = new ApiException(
                HttpStatus.CONFLICT,
                "Duplicate order"
        );

        ResponseEntity<Object> response = errors.api(exception);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());

        Map<?, ?> body = (Map<?, ?>) response.getBody();
        Map<?, ?> error = (Map<?, ?>) body.get("error");

        assertEquals("CONFLICT", error.get("code"));
        assertEquals("Duplicate order", error.get("message"));
    }

    @Test
    void handlesBadRequestInternalException() {
        Exception exception = new IllegalArgumentException("Bad input");

        MockHttpServletRequest servletRequest =
                new MockHttpServletRequest();

        ServletWebRequest request =
                new ServletWebRequest(servletRequest);

        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Test", "test-value");

        ResponseEntity<Object> response =
                errors.handleExceptionInternal(
                        exception,
                        null,
                        headers,
                        HttpStatus.BAD_REQUEST,
                        request
                );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("test-value", response.getHeaders().getFirst("X-Test"));

        Map<?, ?> body = (Map<?, ?>) response.getBody();
        Map<?, ?> error = (Map<?, ?>) body.get("error");

        assertEquals("BAD_REQUEST", error.get("code"));
        assertEquals("Invalid request", error.get("message"));
    }

    @Test
    void handlesNotFoundInternalException() {
        Exception exception = new RuntimeException("Missing resource");

        MockHttpServletRequest servletRequest =
                new MockHttpServletRequest();

        ServletWebRequest request =
                new ServletWebRequest(servletRequest);

        ResponseEntity<Object> response =
                errors.handleExceptionInternal(
                        exception,
                        null,
                        new HttpHeaders(),
                        HttpStatus.NOT_FOUND,
                        request
                );

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());

        Map<?, ?> body = (Map<?, ?>) response.getBody();
        Map<?, ?> error = (Map<?, ?>) body.get("error");

        assertEquals("NOT_FOUND", error.get("code"));
        assertEquals("Invalid request", error.get("message"));
    }
}