package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialCache;
import com.kholodilin.collector.integration.credentials.CredentialResolver;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.sun.net.httpserver.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import tools.jackson.databind.json.JsonMapper;

class GitHubSourceReaderTest {
  HttpServer server;
  URI endpoint;
  AtomicInteger permits = new AtomicInteger(),
      reports = new AtomicInteger(),
      resolved = new AtomicInteger(),
      calls = new AtomicInteger(),
      failAcquires = new AtomicInteger(),
      beginSends = new AtomicInteger();
  int denyBeginSendFrom = Integer.MAX_VALUE;
  List<String> resources = new ArrayList<>();
  List<String> requestIds = new ArrayList<>();
  HttpHandler source;
  GitHubSourceReader reader;
  GitHubRequestLimiter limiter;
  GitHubPermitAcquirer acquirer;
  ConditionalGetExchange conditional;
  CredentialedGitHubRequest requests;
  JsonMapper json = JsonMapper.builder().build();
  JobRequest job =
      new JobRequest(
          VERSION,
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          TaskType.STATS,
          new RepositoryTarget("202", "owner", "repo"),
          LocalDate.now(),
          1,
          Parameters.repository(),
          "results",
          Instant.now().plusSeconds(600),
          new AuthorizationScope("ctx", "main"));

  @BeforeEach
  void setup() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    server.createContext(
        "/internal/v1/github-budget/acquire",
        exchange -> {
          var body = json.readTree(exchange.getRequestBody().readAllBytes());
          resources.add(body.path("resource").asText());
          requestIds.add(body.path("requestId").asText());
          permits.incrementAndGet();
          if (failAcquires.getAndDecrement() > 0) {
            respond(exchange, 500, "");
            return;
          }
          respond(
              exchange,
              200,
              json.writeValueAsString(
                  Map.of(
                      "permitId",
                      UUID.randomUUID(),
                      "leasedUntil",
                      Instant.now().plusSeconds(60))));
        });
    server.createContext(
        "/internal/v1/github-budget/begin-send",
        exchange -> {
          exchange.getRequestBody().readAllBytes();
          int sent = beginSends.incrementAndGet();
          respond(exchange, sent >= denyBeginSendFrom ? 503 : 204, "");
        });
    server.createContext(
        "/internal/v1/github-budget/report",
        exchange -> {
          reports.incrementAndGet();
          exchange.getRequestBody().readAllBytes();
          respond(exchange, 204, "");
        });
    server.createContext(
        "/",
        exchange -> {
          calls.incrementAndGet();
          source.handle(exchange);
        });
    server.start();
    var credentials =
        new CredentialSettings(
            Duration.ofHours(2),
            100,
            1000,
            Duration.ofSeconds(5),
            Duration.ofSeconds(1),
            Duration.ofSeconds(1),
            List.of(
                new CredentialSettings.Origin(
                    "rgm", endpoint, "node-service-secret-0123456789012345")));
    CredentialResolver resolver =
        (origin, request) -> {
          int version = resolved.incrementAndGet();
          return new CredentialLease(
              VERSION,
              "ctx",
              "main",
              Integer.toString(version),
              "github-token-" + version,
              null,
              Instant.now().plusSeconds(600),
              "github:user:1");
        };
    var ticker = com.github.benmanes.caffeine.cache.Ticker.systemTicker();
    var clock = Clock.systemUTC();
    var store =
        new com.kholodilin.collector.integration.credentials.CredentialCacheStore(
            credentials,
            clock,
            com.kholodilin.collector.integration.credentials.CredentialCacheFactory.projects(
                credentials, clock, ticker),
            com.kholodilin.collector.integration.credentials.CredentialCacheFactory.secrets(
                credentials, clock, ticker));
    var fetcher =
        new com.kholodilin.collector.integration.credentials.CredentialSecretFetcher(
            store, resolver);
    var cacheReader =
        new com.kholodilin.collector.integration.credentials.CredentialCacheReader(store, fetcher);
    var cache = new CredentialCache(store, cacheReader);
    var pacer = mock(LocalGitHubPacer.class);
    when(pacer.tryAcquire(anyString(), anyString()))
        .thenAnswer(invocation -> Optional.of((CredentialedGitHubRequest.Permit) () -> {}));
    var execution =
        new ExecutionSettings(
            endpoint,
            Duration.ofMinutes(1),
            Duration.ofMillis(250),
            Duration.ofSeconds(1),
            5,
            5,
            5 * 1024 * 1024);
    var budget =
        new GitHubBudgetClient(
            credentials,
            com.kholodilin.collector.configuration.NoRedirectRestClient.create(
                credentials.connectTimeout(), credentials.readTimeout()));
    acquirer = new GitHubPermitAcquirer(pacer, budget, execution, clock);
    limiter = new GitHubRequestLimiter(acquirer, new GitHubRateLimitObserver(clock), budget);
    var projector = new GitHubJsonProjector(json);
    var exchange =
        new GitHubResponseExchange(execution, json, projector, limiter, Clock.systemUTC());
    var conditionalCache = new ConditionalGetCache();
    conditional = new ConditionalGetExchange(conditionalCache, exchange);
    requests = new CredentialedGitHubRequest(cache, limiter);
    reader =
        new GitHubSourceReader(
            execution,
            com.kholodilin.collector.configuration.NoRedirectRestClient.create(
                execution.requestTimeout(), execution.requestTimeout()),
            requests,
            conditional,
            limiter,
            acquirer,
            Clock.systemUTC());
  }

  void respond(HttpExchange exchange, int status, String text) throws java.io.IOException {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
    if (status != 204) exchange.getResponseBody().write(bytes);
    exchange.close();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void everyNetworkCallReportsItsPermitAndNeverCachesLocally() {
    source =
        exchange -> {
          assertThat(exchange.getRequestHeaders().getFirst("Authorization"))
              .isEqualTo("Bearer github-token-1");
          respond(exchange, 200, "{\"stargazers_count\":0}");
        };
    assertThat(
            reader
                .fetch("rgm", job, "repository", "GET", "/repos/owner/repo", null, false)
                .path("stargazers_count")
                .asInt())
        .isZero();
    reader.fetch("rgm", job, "repository", "GET", "/repos/owner/repo", null, false);
    assertThat(calls.get()).isEqualTo(2);
    assertThat(permits.get()).isEqualTo(2);
    assertThat(reports.get()).isEqualTo(2);
    assertThat(resources).containsExactly("core", "core");
  }

  @Test
  void rejectedTokenRefreshesExactlyOnceAndRetryGetsANewSharedPermit() {
    source = exchange -> respond(exchange, calls.get() == 1 ? 401 : 200, "{}");
    reader.fetch("rgm", job, "repository", "GET", "/repos/owner/repo", null, false);
    assertThat(resolved.get()).isEqualTo(2);
    assertThat(permits.get()).isEqualTo(2);
    assertThat(reports.get()).isEqualTo(2);
  }

  @Test
  void rateLimitIsDeferredWithoutRefreshingTheCredential() {
    source =
        exchange -> {
          exchange.getResponseHeaders().set("Retry-After", "60");
          respond(exchange, 429, "{}");
        };
    assertThatThrownBy(() ->
            reader.fetch("rgm", job, "search", "GET", "/search/repositories?q=test", null, false))
        .isInstanceOfSatisfying(
            GitHubRateLimitedException.class,
            e -> assertThat(e.retryAt()).isAfter(Instant.now().plusSeconds(30)));
    assertThat(resolved.get()).isEqualTo(1);
    assertThat(resources).containsExactly("search");
  }

  @Test
  void contributorLinkCountAndMissingOptionalFilePreserveMeaning() {
    source =
        exchange -> {
          exchange
              .getResponseHeaders()
              .set(
                  "Link",
                  "<https://api.github.com/repos/owner/repo/contributors?per_page=1&page=137>; rel=\"last\"");
          respond(exchange, 200, "[{\"login\":\"someone\"}]");
        };
    assertThat(
            reader
                .fetch(
                    "rgm",
                    job,
                    "contributor-count",
                    "GET",
                    "/repos/owner/repo/contributors?per_page=1",
                    null,
                    false)
                .path("total")
                .asInt())
        .isEqualTo(137);
    source = exchange -> respond(exchange, 404, "{}");
    assertThat(
            reader
                .fetch("rgm", job, "readme", "GET", "/repos/owner/repo/readme", null, true)
                .isNull())
        .isTrue();
    assertThat(resolved.get()).isEqualTo(1);
  }

  @Test
  void redirectsNeverCarryTheGithubSecretToAnotherEndpoint() {
    source =
        exchange -> {
          exchange.getResponseHeaders().set("Location", endpoint + "/leak");
          respond(exchange, 307, "");
        };
    assertThatThrownBy(
            () -> reader.fetch("rgm", job, "repository", "GET", "/repos/owner/repo", null, false))
        .isInstanceOf(GitHubSourceUnavailableException.class);
    assertThat(calls.get()).isEqualTo(1);
  }

  @Test
  void conditionalGetReusesCachedBodyOn304AndRefetchesWithoutValidatorsWhenMissing() {
    AtomicInteger phase = new AtomicInteger();
    source =
        exchange -> {
          int n = phase.incrementAndGet();
          if (n == 1) {
            exchange.getResponseHeaders().set("ETag", "\"v1\"");
            exchange.getResponseHeaders().set("Last-Modified", "Mon, 01 Jun 2026 12:00:00 GMT");
            respond(exchange, 200, "{\"stargazers_count\":7}");
            return;
          }
          if (n == 2) {
            assertThat(exchange.getRequestHeaders().getFirst("If-None-Match")).isEqualTo("\"v1\"");
            assertThat(exchange.getRequestHeaders().getFirst("If-Modified-Since"))
                .isEqualTo("Mon, 01 Jun 2026 12:00:00 GMT");
            respond(exchange, 304, "");
            return;
          }
          respond(exchange, 200, "{\"stargazers_count\":7}");
        };
    assertThat(
            reader
                .fetch("rgm", job, "repository", "GET", "/repos/owner/repo", null, false)
                .path("stargazers_count")
                .asInt())
        .isEqualTo(7);
    assertThat(
            reader
                .fetch("rgm", job, "repository", "GET", "/repos/owner/repo", null, false)
                .path("stargazers_count")
                .asInt())
        .isEqualTo(7);
    assertThat(calls.get()).isEqualTo(2);
    assertThat(permits.get()).isEqualTo(2);
  }

  @Test
  void graphqlPostSkipsConditionalValidators() {
    source =
        exchange -> {
          assertThat(exchange.getRequestHeaders().getFirst("If-None-Match")).isNull();
          respond(exchange, 200, "{\"data\":{}}");
        };
    reader.fetch(
        "rgm", job, "repository-metrics-batch", "POST", "/graphql", "{\"query\":\"q\"}", false);
    assertThat(calls.get()).isEqualTo(1);
    assertThat(resources).containsExactly("graphql");
  }

  @Test
  void eachSearchPageGetsItsOwnRequestId() {
    source = exchange -> respond(exchange, 200, "{\"items\":[]}");
    reader.fetch("rgm", job, "search", "GET", "/search/repositories?q=a&page=1", null, false);
    reader.fetch("rgm", job, "search", "GET", "/search/repositories?q=a&page=2", null, false);
    assertThat(requestIds).hasSize(2);
    assertThat(requestIds.get(0)).isNotEqualTo(requestIds.get(1));
    assertThat(permits).hasValue(2);
  }

  @Test
  void transportRetryOfOneAcquireKeepsTheSameRequestId() {
    failAcquires.set(1);
    source = exchange -> respond(exchange, 200, "{}");
    reader.fetch("rgm", job, "repository", "GET", "/repos/owner/repo", null, false);
    assertThat(requestIds).hasSize(2);
    assertThat(requestIds.get(0)).isEqualTo(requestIds.get(1));
    assertThat(calls).hasValue(1);
  }

  @Test
  void notModifiedWithoutABodyDoesNotSendTheRefetchWhenBeginSendIsDenied() {
    denyBeginSendFrom = 2;
    source = exchange -> respond(exchange, 304, "");
    assertThatThrownBy(
            () -> reader.fetch("rgm", job, "repository", "GET", "/repos/owner/repo", null, false))
        .isInstanceOf(GitHubRateLimitedException.class);
    assertThat(calls).hasValue(1);
    assertThat(permits).hasValue(2);
    assertThat(beginSends).hasValue(2);
  }

  @Test
  void public429WithRetryAfterWaitsInsteadOfATechnicalFailure() {
    source =
        exchange -> {
          exchange.getResponseHeaders().set("Retry-After", "30");
          respond(exchange, 429, "{\"message\":\"slow down\"}");
        };
    JobRequest publicJob =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            TaskType.STATS,
            new RepositoryTarget("202", "owner", "repo"),
            LocalDate.now(),
            1,
            Parameters.repository(true),
            "results",
            Instant.now().plusSeconds(600),
            new AuthorizationScope("ctx", "main"));
    GitHubSourceReader anonymous = publicReader(false);
    GitHubSourceReader bot = publicReader(true);
    int before = calls.get();
    assertThatThrownBy(() ->
            anonymous.fetch(
                "rgm", publicJob, "repository", "GET", "/repos/owner/repo", null, false))
        .isInstanceOf(GitHubRateLimitedException.class);
    assertThatThrownBy(() ->
            bot.fetch("rgm", publicJob, "repository", "GET", "/repos/owner/repo", null, false))
        .isInstanceOf(GitHubRateLimitedException.class);
    assertThat(calls.get() - before).isEqualTo(2);
  }

  private GitHubSourceReader publicReader(boolean bot) {
    var access =
        bot
            ? new com.kholodilin.collector.model.PublicAccessSettings(
                true, "bot-token", "github:bot:8800130030", false, "default")
            : new com.kholodilin.collector.model.PublicAccessSettings(
                true, null, null, true, "default");
    var execution =
        new ExecutionSettings(
            endpoint,
            Duration.ofMinutes(1),
            Duration.ofMillis(250),
            Duration.ofSeconds(1),
            5,
            5,
            5 * 1024 * 1024,
            null,
            access);
    return new GitHubSourceReader(
        execution,
        com.kholodilin.collector.configuration.NoRedirectRestClient.create(
            execution.requestTimeout(), execution.requestTimeout()),
        requests,
        conditional,
        limiter,
        acquirer,
        Clock.systemUTC());
  }
}
