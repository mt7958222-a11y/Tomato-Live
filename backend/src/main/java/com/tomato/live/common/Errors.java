
package com.tomato.live.common;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class Errors extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(Errors.class);

    public static Map<String, Object> body(HttpStatus status, String message) {
        return Map.of(
            "error",
            Map.of(
                "code", status.name(),
                "message", message
            )
        );
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Object> api(ApiException e) {
        log.error("API exception: {}", e.getMessage(), e);

        return ResponseEntity
            .status(e.status)
            .body(body(e.status, e.getMessage()));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
        Exception e,
        Object responseBody,
        HttpHeaders headers,
        HttpStatusCode status,
        WebRequest request
    ) {
        log.error(
            "REQUEST FAILURE | Status: {} | Exception: {} | Message: {}",
            status.value(),
            e.getClass().getName(),
            e.getMessage(),
            e
        );

        return new ResponseEntity<>(
            body(
                HttpStatus.valueOf(status.value()),
                "Invalid request"
            ),
            headers,
            status
        );
    }
}