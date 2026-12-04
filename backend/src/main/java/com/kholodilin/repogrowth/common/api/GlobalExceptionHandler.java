package com.kholodilin.repogrowth.common.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(com.kholodilin.idempotency.exception.IdempotencyConflictException.class)
  public ResponseEntity<ApiError> handleIdempotencyConflict(Exception ex) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(
            error(
                ErrorCode.IDEMPOTENCY_CONFLICT, "Idempotency key was used for different content"));
  }

  @ExceptionHandler({
    org.springframework.web.bind.MissingRequestHeaderException.class,
    InvalidIdempotencyKeyException.class
  })
  public ResponseEntity<ApiError> handleInvalidRequest(Exception ex) {
    return ResponseEntity.badRequest()
        .body(error(ErrorCode.VALIDATION_ERROR, "Invalid request parameters or Idempotency-Key"));
  }

  @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
  public ResponseEntity<ApiError> handleDenied(Exception ex) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(error(ErrorCode.FORBIDDEN, "ADMIN role required"));
  }

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<ApiError> handleApi(ApiException ex) {
    log.warn("API error category={} message={}", ex.code(), ex.getMessage());
    HttpStatus status =
        switch (ex.kind()) {
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case VALIDATION -> HttpStatus.BAD_REQUEST;
          case UNAUTHORIZED -> HttpStatus.UNAUTHORIZED;
          case FORBIDDEN -> HttpStatus.FORBIDDEN;
          case CONFLICT -> HttpStatus.CONFLICT;
          case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
    return ResponseEntity.status(status).body(error(ex.code(), ex.getMessage()));
  }

  @ExceptionHandler(GitHubException.class)
  public ResponseEntity<ApiError> handleGitHub(GitHubException ex) {
    log.warn(
        "GitHub error category={} status={} retryable={} message={}",
        ex.errorCode(),
        ex.statusCode(),
        ex.retryable(),
        ex.getMessage());
    HttpStatus status =
        switch (ex.errorCode()) {
          case GITHUB_AUTH_ERROR -> HttpStatus.UNAUTHORIZED;
          case GITHUB_RATE_LIMIT_EXCEEDED -> HttpStatus.TOO_MANY_REQUESTS;
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case VALIDATION_ERROR -> HttpStatus.BAD_REQUEST;
          default -> HttpStatus.BAD_GATEWAY;
        };
    return ResponseEntity.status(status).body(error(ex.errorCode(), ex.getMessage()));
  }

  @ExceptionHandler({MethodArgumentNotValidException.class, ConstraintViolationException.class})
  public ResponseEntity<ApiError> handleValidation(Exception ex) {
    return ResponseEntity.badRequest().body(error(ErrorCode.VALIDATION_ERROR, ex.getMessage()));
  }

  @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
  public ResponseEntity<ApiError> handleUnreadable(Exception ex) {
    return ResponseEntity.badRequest()
        .body(error(ErrorCode.VALIDATION_ERROR, "Invalid request body"));
  }

  /** An unknown URL is a client mistake, so it must not be reported as a server failure. */
  @ExceptionHandler(NoResourceFoundException.class)
  public ResponseEntity<ApiError> handleMissingResource(
      NoResourceFoundException ex, HttpServletRequest request) {
    log.warn("No handler for path={}", request.getRequestURI());
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
        .body(error(ErrorCode.NOT_FOUND, "Not found"));
  }

  @ExceptionHandler(org.springframework.dao.DataAccessException.class)
  public ResponseEntity<ApiError> handleDatabase(Exception ex) {
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .body(error(ErrorCode.INTERNAL_ERROR, "Data temporarily unavailable"));
  }

  @ExceptionHandler({
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
    org.springframework.web.bind.MissingServletRequestParameterException.class
  })
  public ResponseEntity<ApiError> handleParameters(Exception ex) {
    return ResponseEntity.badRequest()
        .body(error(ErrorCode.VALIDATION_ERROR, "Invalid request parameters"));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiError> handleUnknown(Exception ex, HttpServletRequest request) {
    log.error("Unhandled error path={}", request.getRequestURI(), ex);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(error(ErrorCode.INTERNAL_ERROR, "Internal server error"));
  }

  private ApiError error(ErrorCode code, String message) {
    String text = message == null || message.isBlank() ? fallbackMessage(code) : message;
    return new ApiError(code, text, Instant.now(), MDC.get("traceId"));
  }

  private static String fallbackMessage(ErrorCode code) {
    return switch (code) {
      case NOT_FOUND -> "Not found";
      case VALIDATION_ERROR -> "Invalid request";
      case UNAUTHORIZED -> "Authentication required";
      case FORBIDDEN -> "ADMIN role required";
      case IDEMPOTENCY_CONFLICT -> "Idempotency key was used for different content";
      case CONFLICT -> "Conflict";
      case GITHUB_AUTH_ERROR -> "GitHub authentication failed";
      case GITHUB_RATE_LIMIT_EXCEEDED -> "GitHub rate limit exceeded";
      case GITHUB_API_ERROR -> "GitHub API error";
      case DATABASE_ERROR -> "Data temporarily unavailable";
      case INTERNAL_ERROR -> "Internal server error";
    };
  }
}
