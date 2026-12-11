package com.kholodilin.repogrowth.identity.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.kholodilin.repogrowth.common.api.ErrorCode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import tools.jackson.databind.json.JsonMapper;

class AuthJsonHandlersTest {

  private final AuthJsonHandlers handlers = new AuthJsonHandlers(JsonMapper.builder().build());

  @Test
  void wantsBrowserLoginUsesFetchModeOrAcceptHeader() {
    MockHttpServletRequest navigate = new MockHttpServletRequest();
    navigate.addHeader("Sec-Fetch-Mode", "navigate");
    assertThat(AuthJsonHandlers.wantsBrowserLogin(navigate)).isTrue();

    MockHttpServletRequest xhr = new MockHttpServletRequest();
    xhr.addHeader("Sec-Fetch-Mode", "cors");
    xhr.addHeader("Accept", "application/json");
    assertThat(AuthJsonHandlers.wantsBrowserLogin(xhr)).isFalse();

    MockHttpServletRequest html = new MockHttpServletRequest();
    html.addHeader("Accept", "text/html,application/xhtml+xml");
    assertThat(AuthJsonHandlers.wantsBrowserLogin(html)).isTrue();
  }

  @Test
  void commenceReturnsJsonForApiClients() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Accept", "application/json");
    MockHttpServletResponse response = new MockHttpServletResponse();
    handlers.commence(request, response, new BadCredentialsException("bad"));
    assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
    assertThat(response.getContentAsString(StandardCharsets.UTF_8))
        .contains(ErrorCode.UNAUTHORIZED.name());
  }

  @Test
  void commenceRedirectsBrowserNavigationsToLogin() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/github-access");
    request.addHeader("Sec-Fetch-Mode", "navigate");
    MockHttpServletResponse response = new MockHttpServletResponse();
    handlers.commence(request, response, new BadCredentialsException("bad"));
    assertThat(response.getStatus()).isEqualTo(HttpStatus.FOUND.value());
    assertThat(response.getRedirectedUrl()).contains("/login?continue=");

    request = new MockHttpServletRequest("GET", "/elsewhere");
    request.addHeader("Sec-Fetch-Mode", "navigate");
    response = new MockHttpServletResponse();
    handlers.commence(request, response, new BadCredentialsException("bad"));
    assertThat(response.getRedirectedUrl()).isEqualTo("/login");
  }

  @Test
  void handleCsrfFailuresAndAccessDeniedMessages() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Accept", "application/json");
    MockHttpServletResponse response = new MockHttpServletResponse();
    handlers.handle(
        request,
        response,
        new AccessDeniedException("denied", new MissingCsrfTokenException("missing")));
    assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    assertThat(response.getContentAsString(StandardCharsets.UTF_8))
        .contains("CSRF token missing or invalid");

    response = new MockHttpServletResponse();
    handlers.handle(request, response, new AccessDeniedException("custom admin gate"));
    assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains("custom admin gate");

    response = new MockHttpServletResponse();
    handlers.handle(request, response, new InvalidCsrfTokenException(mock(CsrfToken.class), "bad"));
    assertThat(response.getContentAsString(StandardCharsets.UTF_8))
        .contains(ErrorCode.FORBIDDEN.name());

    request.addHeader("Sec-Fetch-Mode", "navigate");
    response = new MockHttpServletResponse();
    handlers.handle(request, response, new AccessDeniedException("denied"));
    assertThat(response.getRedirectedUrl()).contains("/login");
  }
}
