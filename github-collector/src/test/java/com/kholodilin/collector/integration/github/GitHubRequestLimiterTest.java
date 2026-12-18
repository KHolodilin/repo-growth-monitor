package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.kholodilin.collector.configuration.NoRedirectRestClient;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.PacingSettings;
import com.kholodilin.collector.util.GitHubHttp;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import tools.jackson.databind.json.JsonMapper;

class GitHubRequestLimiterTest {
  HttpServer server;
  URI endpoint;
  AtomicInteger acquires = new AtomicInteger();
  AtomicInteger beginSends = new AtomicInteger();
  AtomicInteger reports = new AtomicInteger();
  JsonMapper json = JsonMapper.builder().build();
  JobRequest job =
      new JobRequest(
          VERSION,
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          TaskType.STATS,
          new RepositoryTarget("202", "owner", "repo"),
          LocalDate.of(2030, 1, 1),
          1,
          Parameters.repository(),
          "results",
          Instant.now().plusSeconds(600),
          new AuthorizationScope("ctx", "main"));
  LocalGitHubPacer pacer =
      new LocalGitHubPacer(
          Caffeine.newBuilder().maximumSize(10_000).expireAfterAccess(Duration.ofHours(1)).build(),
          new PacingSettings(
              1,
              Duration.ofMillis(1),
              Duration.ofMillis(1),
              Duration.ofMillis(1),
              10_000L,
              Duration.ofHours(1)));

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    server.createContext(
        "/internal/v1/github-budget/acquire",
        exchange -> {
          acquires.incrementAndGet();
          byte[] body =
              json.writeValueAsString(
                      Map.of(
                          "permitId",
                          UUID.randomUUID(),
                          "leasedUntil",
                          Instant.now().plusSeconds(60)))
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.createContext(
        "/internal/v1/github-budget/begin-send",
        exchange -> {
          beginSends.incrementAndGet();
          exchange.getRequestBody().readAllBytes();
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
        });
    server.createContext(
        "/internal/v1/github-budget/report",
        exchange -> {
          reports.incrementAndGet();
          exchange.getRequestBody().readAllBytes();
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private CredentialSettings settings() {
    return new CredentialSettings(
        Duration.ofHours(2),
        100,
        1000,
        Duration.ofSeconds(5),
        Duration.ofSeconds(1),
        Duration.ofSeconds(1),
        List.of(
            new CredentialSettings.Origin(
                "rgm", endpoint, "node-service-secret-0123456789012345")));
  }

  private ExecutionSettings execution() {
    return new ExecutionSettings(
        URI.create("https://api.github.com"),
        Duration.ofMinutes(1),
        Duration.ofMillis(250),
        Duration.ofSeconds(1),
        5,
        5,
        1024);
  }

  private GitHubRequestLimiter limiter(CredentialSettings settings) {
    GitHubBudgetClient budget =
        new GitHubBudgetClient(
            settings,
            NoRedirectRestClient.create(settings.connectTimeout(), settings.readTimeout()));
    java.time.Clock clock =
        java.time.Clock.fixed(
            java.time.Instant.parse("2026-01-01T00:00:00Z"), java.time.ZoneOffset.UTC);
    GitHubPermitAcquirer acquirer = new GitHubPermitAcquirer(pacer, budget, execution(), clock);
    return new GitHubRequestLimiter(acquirer, new GitHubRateLimitObserver(clock), budget);
  }

  private <T> T scoped(
      GitHubRequestLimiter limiter,
      String origin,
      String resource,
      Function<GitHubRequestLimiter, T> work) {
    return limiter.withRequest(origin, job, resource, () -> work.apply(limiter));
  }

  @Test
  void unsupportedResourceAndUnknownOriginFailClosed() {
    GitHubRequestLimiter limiter = limiter(settings());
    assertThatThrownBy(() ->
            scoped(
                limiter,
                "rgm",
                "actions",
                gate -> gate.acquire(new GitHubQuotaKey("rgm", "main", "202"))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            scoped(
                limiter,
                "missing",
                "core",
                gate -> gate.acquire(new GitHubQuotaKey("missing", "main", "202"))))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  @Test
  void observeRequiresAnActivePermitAndNestedAcquireIsForbidden() {
    GitHubRequestLimiter limiter = limiter(settings());
    assertThatThrownBy(() -> limiter.observe(200, new HttpHeaders()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("scope");

    scoped(
        limiter,
        "rgm",
        "core",
        gate -> {
          assertThatThrownBy(() -> gate.observe(200, new HttpHeaders()))
              .isInstanceOf(IllegalStateException.class)
              .hasMessageContaining("active shared permit");

          CredentialedGitHubRequest.Permit permit =
              gate.acquire(new GitHubQuotaKey("rgm", "main", "202"));
          assertThatThrownBy(() -> gate.acquire(new GitHubQuotaKey("rgm", "main", "202")))
              .isInstanceOf(IllegalStateException.class)
              .hasMessageContaining("Nested");
          HttpHeaders headers = new HttpHeaders();
          headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "1");
          gate.observe(200, headers);
          permit.close();
          assertThat(acquires.get()).isEqualTo(1);
          assertThat(reports.get()).isEqualTo(1);
          permit.close();
          assertThat(reports.get()).isEqualTo(1);
          return null;
        });
  }

  @Test
  void reportFailuresAndNonSuccessBudgetResponsesStayUnavailable() throws Exception {
    server.stop(0);
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    server.createContext(
        "/internal/v1/github-budget/acquire",
        exchange -> {
          exchange.sendResponseHeaders(503, -1);
          exchange.close();
        });
    server.start();
    GitHubRequestLimiter limiter = limiter(settings());
    assertThatThrownBy(() ->
            scoped(
                limiter,
                "rgm",
                "core",
                gate -> gate.acquire(new GitHubQuotaKey("rgm", "main", "202"))))
        .isInstanceOf(CredentialUnavailableException.class)
        .extracting(error -> ((CredentialUnavailableException) error).code())
        .isEqualTo(CredentialUnavailableException.BUDGET_DENIED);

    server.stop(0);
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    AtomicInteger reportCalls = new AtomicInteger();
    server.createContext(
        "/internal/v1/github-budget/acquire",
        exchange -> {
          byte[] body =
              json.writeValueAsString(
                      Map.of(
                          "permitId",
                          UUID.randomUUID(),
                          "leasedUntil",
                          Instant.now().plusSeconds(60)))
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.createContext(
        "/internal/v1/github-budget/begin-send",
        exchange -> {
          exchange.getRequestBody().readAllBytes();
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
        });
    server.createContext(
        "/internal/v1/github-budget/report",
        exchange -> {
          reportCalls.incrementAndGet();
          exchange.sendResponseHeaders(500, -1);
          exchange.close();
        });
    server.start();
    GitHubRequestLimiter reporting = limiter(settings());
    scoped(
        reporting,
        "rgm",
        "core",
        gate -> {
          CredentialedGitHubRequest.Permit permit =
              gate.acquire(new GitHubQuotaKey("rgm", "main", "202"));
          permit.close();
          return null;
        });
    assertThat(reportCalls.get()).isEqualTo(1);
  }
}
