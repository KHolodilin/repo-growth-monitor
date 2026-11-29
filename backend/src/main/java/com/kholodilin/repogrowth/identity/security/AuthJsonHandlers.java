package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.common.api.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class AuthJsonHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

  private final JsonMapper jsonMapper;

  public AuthJsonHandlers(JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  @Override
  public void commence(
      HttpServletRequest request,
      HttpServletResponse response,
      AuthenticationException authException)
      throws IOException {
    write(
        response,
        org.springframework.http.HttpStatus.UNAUTHORIZED,
        ErrorCode.UNAUTHORIZED,
        "Authentication required");
  }

  @Override
  public void handle(
      HttpServletRequest request,
      HttpServletResponse response,
      AccessDeniedException accessDeniedException)
      throws IOException {
    if (isCsrfFailure(accessDeniedException)) {
      write(
          response,
          org.springframework.http.HttpStatus.FORBIDDEN,
          ErrorCode.FORBIDDEN,
          "CSRF token missing or invalid");
      return;
    }
    String message =
        accessDeniedException.getMessage() == null || accessDeniedException.getMessage().isBlank()
            ? "ADMIN role required"
            : accessDeniedException.getMessage();
    write(
        response,
        org.springframework.http.HttpStatus.FORBIDDEN,
        ErrorCode.FORBIDDEN,
        message);
  }

  private static boolean isCsrfFailure(AccessDeniedException ex) {
    if (ex instanceof InvalidCsrfTokenException || ex instanceof MissingCsrfTokenException) {
      return true;
    }
    Throwable cause = ex.getCause();
    return cause instanceof InvalidCsrfTokenException
        || cause instanceof MissingCsrfTokenException;
  }

  private void write(
      HttpServletResponse response,
      org.springframework.http.HttpStatus status,
      ErrorCode code,
      String message)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("code", code.name());
    body.put("message", message);
    jsonMapper.writeValue(response.getOutputStream(), body);
  }
}
