package com.tomato.live.common;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
@RestControllerAdvice
public class Errors extends ResponseEntityExceptionHandler {
  public static Map<String, Object> body(HttpStatus s, String message) {
    return Map.of("error", Map.of("code", s.name(), "message", message));
  }
  @ExceptionHandler(ApiException.class)
  ResponseEntity<Object> api(ApiException e) {
    return ResponseEntity.status(e.status).body(body(e.status, e.getMessage()));
  }
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object b, HttpHeaders h, HttpStatusCode s, WebRequest r) {
    return new ResponseEntity<>(body(HttpStatus.valueOf(s.value()), "Invalid request"), h, s);
  }
}
