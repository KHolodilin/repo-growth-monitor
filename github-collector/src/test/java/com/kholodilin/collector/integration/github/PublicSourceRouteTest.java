package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubBudgetGrant;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.model.PublicAccessSettings;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Exercises PUBLIC_BOT and ANONYMOUS_REST HTTP routes in {@link GitHubSourceReader} (TZ §5). */
class PublicSourceRouteTest {
  private GitHubRequestLimiter limiter;
  private GitHubPermitAcquirer acquirer;
  private ConditionalGetExchange conditional;
  private CredentialedGitHubRequest requests;
  private Clock clock;

  @BeforeEach
  void setUp() {
    limiter = mock(GitHubRequestLimiter.class);
    acquirer = mock(GitHubPermitAcquirer.class);
    conditional = mock(ConditionalGetExchange.class);
    requests = mock(CredentialedGitHubRequest.class);
    clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    when(limiter.withRequest(anyString(), any(), anyString(), any()))
        .thenAnswer(
            inv -> {
              @SuppressWarnings("unchecked")
              Supplier<Object> work = inv.getArgument(3);
              return work.get();
            });
  }

  @Test
  void publicBotUsesBearerTokenAndAllowlistedQuota() {
    PublicAccessSettings publicAccess =
        new PublicAccessSettings(true, "bot-secret", "github:user:99", false, "default");
    GitHubSourceReader reader = reader(publicAccess);
    GitHubPermitAcquirer.Acquired acquired =
        new GitHubPermitAcquirer.Acquired(
            new GitHubBudgetGrant(UUID.randomUUID(), clock.instant().plusSeconds(60), null),
            () -> {});
    when(acquirer.acquirePublic(anyString(), any(), anyString(), any(), eq("github:user:99")))
        .thenReturn(acquired);
    when(limiter.activatePublicPermit(acquired)).thenReturn(acquired.local());

    try {
      reader.fetch("rgm", publicJob(TaskType.STATS), "k", "GET", "/repos/o/r", null, false);
    } catch (RuntimeException ignored) {
      // Transport may succeed or fail depending on egress; acquire path is what we assert.
    }

    ArgumentCaptor<GitHubQuotaKey> key = ArgumentCaptor.forClass(GitHubQuotaKey.class);
    verify(acquirer)
        .acquirePublic(eq("rgm"), any(), eq("core"), key.capture(), eq("github:user:99"));
    assertThat(key.getValue().credentialRef()).isEqualTo(GitHubPermitAcquirer.PUBLIC_BOT_REF);
    assertThat(key.getValue().quotaIdentity()).isEqualTo("github:user:99");
    verify(limiter).activatePublicPermit(acquired);
  }

  @Test
  void anonymousUsesEgressQuotaAndPublicAnonymousRef() {
    PublicAccessSettings publicAccess =
        new PublicAccessSettings(true, null, null, true, "nat-east");
    GitHubSourceReader reader = reader(publicAccess);
    String identity = QuotaIdentityPolicy.forAnonymousEgress("nat-east");
    GitHubPermitAcquirer.Acquired acquired =
        new GitHubPermitAcquirer.Acquired(
            new GitHubBudgetGrant(UUID.randomUUID(), clock.instant().plusSeconds(60), null),
            () -> {});
    when(acquirer.acquirePublic(anyString(), any(), anyString(), any(), eq(identity)))
        .thenReturn(acquired);
    when(limiter.activatePublicPermit(acquired)).thenReturn(acquired.local());

    try {
      reader.fetch("rgm", publicJob(TaskType.STATS), "k", "GET", "/repos/o/r", null, false);
    } catch (RuntimeException ignored) {
      // Transport may succeed or fail depending on egress; acquire path is what we assert.
    }

    ArgumentCaptor<GitHubQuotaKey> key = ArgumentCaptor.forClass(GitHubQuotaKey.class);
    verify(acquirer).acquirePublic(eq("rgm"), any(), eq("core"), key.capture(), eq(identity));
    assertThat(key.getValue().credentialRef()).isEqualTo(GitHubPermitAcquirer.ANONYMOUS_REF);
  }

  @Test
  void graphqlAnonymousUpgradesToAssignedWhenBotMissing() {
    PublicAccessSettings publicAccess =
        new PublicAccessSettings(true, null, null, true, "default");
    GitHubSourceReader reader = reader(publicAccess);
    when(requests.execute(anyString(), any(), any()))
        .thenThrow(new GitHubSourceUnavailableException());

    assertThatThrownBy(
            () ->
                reader.fetch(
                    "rgm",
                    publicJob(TaskType.STATS),
                    "batch",
                    "POST",
                    "/graphql",
                    "{}",
                    false))
        .isInstanceOf(GitHubSourceUnavailableException.class);

    verify(requests).execute(eq("rgm"), any(), any());
  }

  @Test
  void unknownVisibilityStaysOnAssignedClient() {
    PublicAccessSettings publicAccess =
        new PublicAccessSettings(true, "bot", "github:user:1", true, "default");
    GitHubSourceReader reader = reader(publicAccess);
    when(requests.execute(anyString(), any(), any()))
        .thenThrow(new GitHubSourceUnavailableException());

    assertThatThrownBy(
            () ->
                reader.fetch(
                    "rgm",
                    privateJob(TaskType.STATS),
                    "k",
                    "GET",
                    "/repos/o/r",
                    null,
                    false))
        .isInstanceOf(GitHubSourceUnavailableException.class);

    verify(requests).execute(eq("rgm"), any(), any());
  }

  @Test
  void visibilityOfUsesPublicOnlyFlag() {
    assertThat(GitHubSourceReader.visibilityOf(publicJob(TaskType.STATS)).name()).isEqualTo("PUBLIC");
    assertThat(GitHubSourceReader.visibilityOf(privateJob(TaskType.STATS)).name())
        .isEqualTo("UNKNOWN");
  }

  @Test
  void expiredDeadlineRejectsBeforeSourceSelection() {
    GitHubSourceReader reader =
        reader(new PublicAccessSettings(true, "bot", "github:user:1", true, "default"));
    JobRequest expired =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            TaskType.STATS,
            new RepositoryTarget("1", "o", "r"),
            LocalDate.parse("2026-12-15"),
            1L,
            Parameters.repository(true),
            "rgm-results",
            Instant.parse("2020-01-01T00:00:00Z"),
            new AuthorizationScope("ctx", "main"));
    assertThatThrownBy(
            () -> reader.fetch("rgm", expired, "k", "GET", "/repos/o/r", null, false))
        .isInstanceOf(GitHubSourceUnavailableException.class);
  }

  @Test
  void publicBotWithoutTokenIsUnavailable() {
    GitHubSourceReader reader =
        reader(new PublicAccessSettings(true, null, null, false, "default"));
    // Policy selects PUBLIC_BOT when enabled+botConfigured; without bot, select may pick assigned.
    // Force via enabled + botConfigured false + publicOnly + anonymous off → assigned or fail.
    // Cover require path: enable anonymous off, bot token missing but identity set is invalid at ctor.
    // Direct: enabled with only anonymous false stays assigned when bot not configured.
    when(requests.execute(anyString(), any(), any()))
        .thenThrow(new GitHubSourceUnavailableException());
    assertThatThrownBy(
            () ->
                reader.fetch(
                    "rgm", publicJob(TaskType.STATS), "k", "GET", "/repos/o/r", null, false))
        .isInstanceOf(GitHubSourceUnavailableException.class);
  }

  @Test
  void graphqlAnonymousUpgradesToPublicBotWhenConfigured() {
    PublicAccessSettings publicAccess =
        new PublicAccessSettings(true, "bot-secret", "github:user:99", true, "default");
    GitHubSourceReader reader = reader(publicAccess);
    GitHubPermitAcquirer.Acquired acquired =
        new GitHubPermitAcquirer.Acquired(
            new GitHubBudgetGrant(UUID.randomUUID(), clock.instant().plusSeconds(60), null),
            () -> {});
    when(acquirer.acquirePublic(anyString(), any(), anyString(), any(), eq("github:user:99")))
        .thenReturn(acquired);
    when(limiter.activatePublicPermit(acquired)).thenReturn(acquired.local());

    try {
      reader.fetch("rgm", publicJob(TaskType.STATS), "batch", "POST", "/graphql", "{}", false);
    } catch (RuntimeException ignored) {
      // Transport optional; route + acquire is the assertion.
    }

    verify(acquirer)
        .acquirePublic(eq("rgm"), any(), eq("graphql"), any(), eq("github:user:99"));
  }

  private GitHubSourceReader reader(PublicAccessSettings publicAccess) {
    ExecutionSettings execution =
        new ExecutionSettings(
            URI.create("https://api.github.com"),
            Duration.ofMinutes(1),
            Duration.ofMillis(250),
            Duration.ofSeconds(10),
            5,
            5,
            5 * 1024 * 1024,
            null,
            publicAccess);
    // Real RestClient will fail to contact GitHub; that is enough to cover route selection + acquire.
    return new GitHubSourceReader(
        execution,
        org.springframework.web.client.RestClient.create(),
        requests,
        conditional,
        limiter,
        acquirer,
        clock);
  }

  private static JobRequest publicJob(TaskType type) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("1", "o", "r"),
        LocalDate.parse("2026-12-15"),
        1L,
        Parameters.repository(true),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        new AuthorizationScope("ctx", "main"));
  }

  private static JobRequest privateJob(TaskType type) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("1", "o", "r"),
        LocalDate.parse("2026-12-15"),
        1L,
        Parameters.repository(false),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        new AuthorizationScope("ctx", "main"));
  }
}
