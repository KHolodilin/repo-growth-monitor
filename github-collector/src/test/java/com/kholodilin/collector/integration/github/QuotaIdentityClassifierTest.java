package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.kholodilin.collector.configuration.NoRedirectRestClient;
import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.credentials.QuotaBucketRegistry;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubBudgetSettings;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubRequestFailureException;
import com.kholodilin.collector.model.PacingSettings;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class QuotaIdentityClassifierTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  private HttpServer server;
  private URI apiBase;
  private final AtomicInteger userCalls = new AtomicInteger();
  private final AtomicReference<byte[]> userBody = new AtomicReference<>();
  private final AtomicInteger userStatus = new AtomicInteger(200);

  private QuotaBucketRegistry registry;
  private QuotaIdentityClassifier classifier;
  private LocalGitHubPacer pacer;
  private GitHubBudgetClient budgetClient;

  private final JobRequest job =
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
          NOW.plusSeconds(600),
          new AuthorizationScope("ctx", "main"));

  @BeforeEach
  void setUp() throws Exception {
    registry = new QuotaBucketRegistry();
    userBody.set("{\"id\":4242}".getBytes(StandardCharsets.UTF_8));
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    apiBase = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    server.createContext(
        "/user",
        exchange -> {
          userCalls.incrementAndGet();
          byte[] body = userBody.get();
          exchange.sendResponseHeaders(userStatus.get(), body.length);
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
          }
        });
    server.start();
    classifier = newClassifier(apiBase, registry, realBudgetClient());
  }

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void ensureClassifiesViaGetUserAndCachesInRegistry() {
    String identity =
        classifier.ensure("rgm", job, "cred-ref", "7", "ghp_test_token_with_enough_chars");

    assertThat(identity).isEqualTo(QuotaIdentityPolicy.forUser(4242));
    assertThat(registry.find("cred-ref", "7")).contains(identity);
    assertThat(userCalls.get()).isEqualTo(1);

    userCalls.set(0);
    assertThat(classifier.ensure("rgm", job, "cred-ref", "7", "other-token")).isEqualTo(identity);
    assertThat(userCalls.get()).isZero();
  }

  @Test
  void http401And403SurfaceAsRequestFailures() {
    userStatus.set(401);
    assertThatThrownBy(() -> classifier.ensure("rgm", job, "a", "1", "token"))
        .isInstanceOf(GitHubRequestFailureException.class)
        .extracting(e -> ((GitHubRequestFailureException) e).status())
        .isEqualTo(401);

    userStatus.set(403);
    assertThatThrownBy(() -> classifier.ensure("rgm", job, "b", "1", "token"))
        .isInstanceOf(GitHubRequestFailureException.class)
        .extracting(e -> ((GitHubRequestFailureException) e).status())
        .isEqualTo(403);
  }

  @Test
  void badUserPayloadFailsClosed() {
    userBody.set("{}".getBytes(StandardCharsets.UTF_8));
    assertThatThrownBy(() -> classifier.ensure("rgm", job, "c", "1", "token"))
        .isInstanceOf(GitHubRequestFailureException.class)
        .extracting(e -> ((GitHubRequestFailureException) e).status())
        .isEqualTo(502);

    userBody.set("{\"id\":0}".getBytes(StandardCharsets.UTF_8));
    assertThatThrownBy(() -> classifier.ensure("rgm", job, "d", "1", "token"))
        .isInstanceOf(GitHubRequestFailureException.class)
        .extracting(e -> ((GitHubRequestFailureException) e).status())
        .isEqualTo(502);

    userStatus.set(500);
    userBody.set("oops".getBytes(StandardCharsets.UTF_8));
    assertThatThrownBy(() -> classifier.ensure("rgm", job, "e", "1", "token"))
        .isInstanceOf(GitHubRequestFailureException.class)
        .extracting(e -> ((GitHubRequestFailureException) e).status())
        .isEqualTo(500);
  }

  @Test
  void pacerDenialBecomesRateLimited() {
    String paceKey = "rgm:" + QuotaIdentityPolicy.SHARED_CLASSIFICATION;
    var held = pacer.tryAcquire(paceKey, "core").orElseThrow();

    assertThatThrownBy(() -> classifier.ensure("rgm", job, "pace", "1", "token"))
        .isInstanceOf(GitHubRateLimitedException.class);

    held.close();
  }

  @Test
  void beginSendRefusalIsRateLimited() {
    GitHubBudgetClient budget = mock(GitHubBudgetClient.class);
    UUID permitId = UUID.randomUUID();
    when(budget.acquire(
            eq("rgm"),
            any(UUID.class),
            eq(job.attemptId()),
            eq("core"),
            eq(QuotaIdentityPolicy.SHARED_CLASSIFICATION)))
        .thenReturn(new GitHubBudgetGrant(permitId, NOW.plusSeconds(60), null));
    when(budget.beginSend("rgm", permitId))
        .thenReturn(new GitHubBudgetClient.BeginSendOutcome(false, NOW.plusSeconds(30)));

    classifier = newClassifier(apiBase, registry, budget);

    assertThatThrownBy(() -> classifier.ensure("rgm", job, "deny-send", "1", "token"))
        .isInstanceOf(GitHubRateLimitedException.class);
    verify(budget).report(eq("rgm"), eq(permitId), any());
  }

  @Test
  void shortLeaseGrantIsRateLimited() {
    GitHubBudgetClient budget = mock(GitHubBudgetClient.class);
    when(budget.acquire(
            eq("rgm"),
            any(UUID.class),
            eq(job.attemptId()),
            eq("core"),
            eq(QuotaIdentityPolicy.SHARED_CLASSIFICATION)))
        .thenReturn(new GitHubBudgetGrant(UUID.randomUUID(), NOW.plusSeconds(1), null));

    classifier = newClassifier(apiBase, registry, budget);

    assertThatThrownBy(() -> classifier.ensure("rgm", job, "short-lease", "1", "token"))
        .isInstanceOf(GitHubRateLimitedException.class);
    verify(budget, never()).beginSend(any(), any());
  }

  @Test
  void transportErrorsMapToServiceUnavailable() throws Exception {
    server.stop(0);
    server = null;

    assertThatThrownBy(() -> classifier.ensure("rgm", job, "down", "1", "token"))
        .isInstanceOf(GitHubRequestFailureException.class)
        .extracting(e -> ((GitHubRequestFailureException) e).status())
        .isEqualTo(503);
  }

  private QuotaIdentityClassifier newClassifier(
      URI apiRoot, QuotaBucketRegistry reg, GitHubBudgetClient budget) {
    ExecutionSettings execution =
        new ExecutionSettings(
            apiRoot,
            Duration.ofMinutes(5),
            Duration.ofMillis(100),
            Duration.ofSeconds(5),
            3,
            5,
            1024);
    JsonMapper json = JsonMapper.builder().build();
    RestClient client = NoRedirectRestClient.create(Duration.ofSeconds(2), Duration.ofSeconds(10));
    pacer =
        new LocalGitHubPacer(
            Caffeine.newBuilder().maximumSize(1_000).build(),
            new PacingSettings(
                1,
                Duration.ofMillis(1),
                Duration.ofMillis(1),
                Duration.ofMillis(1),
                1_000,
                Duration.ofHours(1)));
    budgetClient = budget;
    return new QuotaIdentityClassifier(reg, budget, pacer, execution, CLOCK, json, client);
  }

  private GitHubBudgetClient realBudgetClient() {
    SharedGitHubBudget shared =
        new SharedGitHubBudget(
            new GitHubBudgetSettings(
                3_000, 20, 10, 1, Duration.ofSeconds(60), List.of(), 5_000, 60, 1),
            CLOCK);
    CredentialSettings credentials =
        new CredentialSettings(
            Duration.ofHours(2),
            100,
            1_000,
            Duration.ofSeconds(5),
            Duration.ofSeconds(1),
            Duration.ofSeconds(1),
            List.of(
                new CredentialSettings.Origin(
                    "rgm",
                    URI.create("http://127.0.0.1:9"),
                    "node-service-secret-0123456789012345")));
    return new GitHubBudgetClient(credentials, shared);
  }
}
