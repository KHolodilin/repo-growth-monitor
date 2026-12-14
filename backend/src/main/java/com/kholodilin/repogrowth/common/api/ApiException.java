package com.kholodilin.repogrowth.common.api;

public class ApiException extends RuntimeException {

  private final ErrorCode code;
  private final ApiFailureKind kind;

  public ApiException(ErrorCode code, ApiFailureKind kind, String message) {
    super(message);
    this.code = code;
    this.kind = kind;
  }

  public ApiException(ErrorCode code, ApiFailureKind kind, String message, Throwable cause) {
    super(message, cause);
    this.code = code;
    this.kind = kind;
  }

  public ErrorCode code() {
    return code;
  }

  public ApiFailureKind kind() {
    return kind;
  }

  public static ApiException notFound(String message) {
    return new ApiException(ErrorCode.NOT_FOUND, ApiFailureKind.NOT_FOUND, message);
  }

  public static ApiException validation(String message) {
    return new ApiException(ErrorCode.VALIDATION_ERROR, ApiFailureKind.VALIDATION, message);
  }

  public static ApiException unauthorized(String message) {
    return new ApiException(ErrorCode.UNAUTHORIZED, ApiFailureKind.UNAUTHORIZED, message);
  }

  public static ApiException forbidden(String message) {
    return new ApiException(ErrorCode.FORBIDDEN, ApiFailureKind.FORBIDDEN, message);
  }

  public static ApiException conflict(String message) {
    return new ApiException(ErrorCode.CONFLICT, ApiFailureKind.CONFLICT, message);
  }

  public static ApiException serviceUnavailable(String message) {
    return new ApiException(ErrorCode.INTERNAL_ERROR, ApiFailureKind.UNAVAILABLE, message);
  }
}
