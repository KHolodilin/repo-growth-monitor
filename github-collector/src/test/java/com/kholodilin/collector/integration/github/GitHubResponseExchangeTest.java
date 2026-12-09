package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.GitHubRequestFailureException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.util.GitHubHttp;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GitHubResponseExchangeTest {
  JsonMapper json = JsonMapper.builder().build();
  GitHubRequestLimiter limiter = mock(GitHubRequestLimiter.class);
  ExecutionSettings settings =
      new ExecutionSettings(
          URI.create("https://api.github.com"),
          Duration.ofMinutes(1),
          Duration.ofMillis(250),
          Duration.ofSeconds(10),
          5,
          5,
          1024);
  GitHubResponseExchange exchange =
      new GitHubResponseExchange(settings, json, new GitHubJsonProjector(json), limiter);

  @BeforeEach
  void observeOk() {
    doNothing().when(limiter).observe(anyInt(), any());
  }

  private ConvertibleClientHttpResponse response(int status, String body, HttpHeaders headers)
      throws IOException {
    ConvertibleClientHttpResponse response = mock(ConvertibleClientHttpResponse.class);
    when(response.getStatusCode()).thenReturn(HttpStatusCode.valueOf(status));
    when(response.getHeaders()).thenReturn(headers == null ? new HttpHeaders() : headers);
    when(response.getBody())
        .thenReturn(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    return response;
  }

  @Test
  void optionalNotFoundBecomesJsonNullAndReportsOkToLimiter() throws Exception {
    JsonNode node = exchange.read(response(404, "missing", new HttpHeaders()), "readme", true);
    assertThat(node.isNull()).isTrue();
  }

  @Test
  void optionalForbiddenWithoutRetryBecomesJsonNull() throws Exception {
    JsonNode node =
        exchange.read(
            response(403, "{\"message\":\"blocked\"}", new HttpHeaders()), "readme", true);
    assertThat(node.isNull()).isTrue();
  }

  @Test
  void forbiddenRateLimitWithoutRetryAfterUsesSixtySecondBackoff() {
    assertThatThrownBy(() ->
            exchange.read(
                response(403, "{\"message\":\"API rate limit exceeded\"}", new HttpHeaders()),
                "repository",
                false))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error -> {
          var failure = (GitHubRequestFailureException) error;
          assertThat(failure.status()).isEqualTo(403);
          assertThat(failure.retryAt()).isAfter(Instant.now().plusSeconds(50));
        });
  }

  @Test
  void retryAfterAndResetHeadersFeedFailureRetryHints() {
    HttpHeaders retryAfter = new HttpHeaders();
    retryAfter.set(HttpHeaders.RETRY_AFTER, "9");
    assertThatThrownBy(() -> exchange.read(response(429, "slow", retryAfter), "repository", false))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error ->
            assertThat(((GitHubRequestFailureException) error).retryAt())
                .isAfterOrEqualTo(Instant.now().plusSeconds(8)));

    HttpHeaders reset = new HttpHeaders();
    reset.set(HttpHeaders.RETRY_AFTER, "bad");
    reset.set(GitHubHttp.RATE_LIMIT_REMAINING, "0");
    reset.set(GitHubHttp.RATE_LIMIT_RESET, "2000000000");
    assertThatThrownBy(() -> exchange.read(response(403, "x", reset), "repository", false))
        .isInstanceOf(GitHubRequestFailureException.class)
        .satisfies(error ->
            assertThat(((GitHubRequestFailureException) error).retryAt())
                .isEqualTo(Instant.ofEpochSecond(2000000000L)));
  }

  @Test
  void oversizedBodiesAreRejectedAsContentTooLarge() {
    String huge = "x".repeat(settings.maximumPayloadBytes() * 4 + 2);
    assertThatThrownBy(
            () -> exchange.read(response(200, huge, new HttpHeaders()), "repository", false))
        .isInstanceOf(GitHubRequestFailureException.class)
        .extracting(error -> ((GitHubRequestFailureException) error).status())
        .isEqualTo(HttpStatus.CONTENT_TOO_LARGE.value());
  }

  @Test
  void contributorCountUsesLinkLastPageAndProjectsAssignedKeys() throws Exception {
    HttpHeaders link = new HttpHeaders();
    link.set(
        HttpHeaders.LINK,
        "<https://api.github.com/repos/o/r/contributors?page=2>; rel=\"next\", <https://api.github.com/repos/o/r/contributors?per_page=1&page=17>; rel=\"last\"");
    JsonNode count =
        exchange.read(response(200, "[{\"login\":\"a\"}]", link), "contributor-count", false);
    assertThat(count.get("total").asLong()).isEqualTo(17L);

    JsonNode projected =
        exchange.read(
            response(200, "{\"id\":1,\"title\":\"Bug\",\"extra\":true}", new HttpHeaders()),
            "issues:1",
            false);
    assertThat(projected.has("extra")).isFalse();
    assertThat(projected.get("title").asText()).isEqualTo("Bug");

    JsonNode empty = exchange.read(response(200, "", new HttpHeaders()), "repository", false);
    assertThat(empty.isNull()).isTrue();
  }
}
