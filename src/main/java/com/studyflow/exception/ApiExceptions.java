package com.studyflow.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/** Friendly, consistent JSON errors: { "error": "message" }. */
public final class ApiExceptions {

    private ApiExceptions() {
    }

    public static class NotFound extends RuntimeException {
        public NotFound(String message) { super(message); }
    }

    public static class BadRequest extends RuntimeException {
        public BadRequest(String message) { super(message); }
    }

    public static class Unauthorized extends RuntimeException {
        public Unauthorized(String message) { super(message); }
    }

    public static class Forbidden extends RuntimeException {
        public Forbidden(String message) { super(message); }
    }

    public static class TooManyRequests extends RuntimeException {
        public TooManyRequests(String message) { super(message); }
    }

    public static class Conflict extends RuntimeException {
        public Conflict(String message) { super(message); }
    }

    @RestControllerAdvice
    public static class Handler {

        @ExceptionHandler(NotFound.class)
        ResponseEntity<Map<String, String>> notFound(NotFound e) {
            return body(HttpStatus.NOT_FOUND, e.getMessage());
        }

        @ExceptionHandler(BadRequest.class)
        ResponseEntity<Map<String, String>> badRequest(BadRequest e) {
            return body(HttpStatus.BAD_REQUEST, e.getMessage());
        }

        @ExceptionHandler(Unauthorized.class)
        ResponseEntity<Map<String, String>> unauthorized(Unauthorized e) {
            return body(HttpStatus.UNAUTHORIZED, e.getMessage());
        }

        @ExceptionHandler(Forbidden.class)
        ResponseEntity<Map<String, String>> forbidden(Forbidden e) {
            return body(HttpStatus.FORBIDDEN, e.getMessage());
        }

        @ExceptionHandler(TooManyRequests.class)
        ResponseEntity<Map<String, String>> tooMany(TooManyRequests e) {
            return body(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        }

        @ExceptionHandler(Conflict.class)
        ResponseEntity<Map<String, String>> conflict(Conflict e) {
            return body(HttpStatus.CONFLICT, e.getMessage());
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        ResponseEntity<Map<String, String>> validation(MethodArgumentNotValidException e) {
            FieldError first = e.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
            String message = first != null && first.getDefaultMessage() != null
                    ? first.getDefaultMessage() : "Please check the form and try again.";
            return body(HttpStatus.BAD_REQUEST, message);
        }

        @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
        ResponseEntity<Map<String, String>> tooLarge(
                org.springframework.web.multipart.MaxUploadSizeExceededException e) {
            return body(HttpStatus.BAD_REQUEST, "File is too large. Please upload a file under 10 MB.");
        }

        @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
        ResponseEntity<Map<String, String>> duplicate(
                org.springframework.dao.DataIntegrityViolationException e) {
            // Unique-constraint clash (duplicate record): friendly message,
            // details stay in the server log.
            org.slf4j.LoggerFactory.getLogger(Handler.class)
                    .warn("Duplicate/integrity conflict: {}", e.getMostSpecificCause().getMessage());
            return body(HttpStatus.CONFLICT,
                    "That record already exists or conflicts with existing data. Nothing was changed.");
        }

        @ExceptionHandler(Exception.class)
        ResponseEntity<Map<String, String>> unexpected(Exception e) {
            // Details go to the server log, never to the browser.
            org.slf4j.LoggerFactory.getLogger(Handler.class).error("Unexpected error", e);
            return body(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on the server. Please try again.");
        }

        private ResponseEntity<Map<String, String>> body(HttpStatus status, String message) {
            Map<String, String> map = new LinkedHashMap<>();
            map.put("error", message);
            return ResponseEntity.status(status).body(map);
        }
    }
}
