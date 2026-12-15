package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.model.ConditionalGetMustRefetchException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.util.ConditionalGetPolicy.Validators;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** U27 / IT35 — Conditional GET reuse, refetch, and page-scoped validators. */
class ConditionalGetExchangeTest {
  JsonMapper json = JsonMapper.builder().build();
  ConditionalGetCache cache = new ConditionalGetCache();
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
      new GitHubResponseExchange(
          settings, json, new GitHubJsonProjector(json), limiter, Clock.systemUTC());
  ConditionalGetExchange conditional = new ConditionalGetExchange(cache, exchange);

  @BeforeEach
  void observeOk() {
    doNothing().when(limiter).observe(anyInt(), any());
  }

  private ConvertibleClientHttpResponse response(int status, String body, HttpHeaders headers)
      throws Exception {
    ConvertibleClientHttpResponse response = mock(ConvertibleClientHttpResponse.class);
    when(response.getStatusCode()).thenReturn(HttpStatusCode.valueOf(status));
    when(response.getHeaders()).thenReturn(headers == null ? new HttpHeaders() : headers);
    when(response.getBody())
        .thenReturn(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    return response;
  }

  @Test
  void storesValidatorsAndReusesBodyOn304() throws Exception {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.ETAG, "\"v1\"");
    JsonNode first =
        conditional.read(
            "/repos/o/r", response(200, "{\"stargazers_count\":3}", headers), "repository", false);
    assertThat(first.path("stargazers_count").asInt()).isEqualTo(3);
    assertThat(cache.find("/repos/o/r")).isPresent();

    JsonNode reused =
        conditional.read("/repos/o/r", response(304, "", new HttpHeaders()), "repository", false);
    assertThat(reused.path("stargazers_count").asInt()).isEqualTo(3);
  }

  @Test
  void missingCachedBodyOn304ForcesRefetch() throws Exception {
    assertThatThrownBy(() ->
            conditional.read(
                "/repos/o/r/page2", response(304, "", new HttpHeaders()), "repository", false))
        .isInstanceOf(ConditionalGetMustRefetchException.class);
    assertThat(cache.find("/repos/o/r/page2")).isEmpty();
  }

  @Test
  void pageTwoValidatorsDoNotReplacePageOne() throws Exception {
    HttpHeaders page1 = new HttpHeaders();
    page1.set(HttpHeaders.ETAG, "\"p1\"");
    conditional.read(
        "/repos/o/r?page=1",
        response(200, "{\"stargazers_count\":1}", page1),
        "repository",
        false);
    HttpHeaders page2 = new HttpHeaders();
    page2.set(HttpHeaders.ETAG, "\"p2\"");
    conditional.read(
        "/repos/o/r?page=2",
        response(200, "{\"stargazers_count\":2}", page2),
        "repository",
        false);

    assertThat(cache.find("/repos/o/r?page=1").orElseThrow().validators().etag()).isEqualTo("\"p1\"");
    assertThat(cache.find("/repos/o/r?page=2").orElseThrow().validators().etag()).isEqualTo("\"p2\"");
  }

  @Test
  void fetchWithOptionalRefetchClearsValidatorsOnce() {
    JsonNode body =
        conditional.fetchWithOptionalRefetch(
            "/x",
            validators -> {
              assertThat(validators).isEmpty();
              throw new ConditionalGetMustRefetchException("/x");
            },
            validators -> {
              assertThat(validators).isEmpty();
              return json.readTree("{\"ok\":true}");
            });
    assertThat(body.path("ok").asBoolean()).isTrue();
  }

  @Test
  void validatorsForReturnsStoredEtag() {
    cache.put("/k", new Validators("\"e\"", null), json.readTree("{}"));
    assertThat(conditional.validatorsFor("/k").orElseThrow().etag()).isEqualTo("\"e\"");
  }

  @Test
  void emptyValidatorsClearCacheEntry() {
    cache.put("/k", new Validators("\"e\"", null), json.readTree("{}"));
    cache.put("/k", new Validators(null, null), json.readTree("{}"));
    assertThat(cache.find("/k")).isEmpty();
    cache.put("/k", new Validators("\"e\"", null), json.readTree("{}"));
    cache.invalidate("/k");
    cache.clear();
    assertThat(cache.find("/k")).isEmpty();
  }
}
