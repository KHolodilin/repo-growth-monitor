package com.kholodilin.repogrowth.catalog.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.OwnerObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositoryHealthFacts;
import com.kholodilin.repogrowth.catalog.repository.GitHubOwnerJdbcRepository;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CatalogSnapshotApplyWatchersTest {
  private RepositoryJdbcRepository repositories;
  private GitHubOwnerJdbcRepository owners;
  private CatalogSnapshotApply apply;
  private final Instant now = Instant.parse("2026-11-29T10:00:00Z");

  @BeforeEach
  void setUp() {
    repositories = mock(RepositoryJdbcRepository.class);
    owners = mock(GitHubOwnerJdbcRepository.class);
    apply = new CatalogSnapshotApply(repositories, owners);
    when(owners.upsert(anyLong(), any(), any(), any(), any()))
        .thenReturn(new GitHubOwner(1L, 10L, "acme", OwnerType.USER, null, null, now, now));
  }

  @Test
  void discoveryKeepsPreviousWatchersWhenRemoteWatchersUnknown() {
    when(repositories.findByGithubId(99L)).thenReturn(Optional.of(repository(7)));
    when(repositories.upsertKeepingTracking(any()))
        .thenAnswer(inv -> withId(inv.getArgument(0), 13L));

    apply.upsertDiscovered(observation(null), now);

    verify(repositories)
        .upsertKeepingTracking(argThat(repo -> Integer.valueOf(7).equals(repo.watchers())));
  }

  @Test
  void discoveryStoresMeasuredZeroWatchers() {
    when(repositories.findByGithubId(99L)).thenReturn(Optional.empty());
    when(repositories.upsertKeepingTracking(any()))
        .thenAnswer(inv -> {
          Repository incoming = inv.getArgument(0);
          return withId(incoming, 13L);
        });

    apply.upsertDiscovered(observation(0L), now);

    verify(repositories)
        .upsertKeepingTracking(argThat(repo -> Integer.valueOf(0).equals(repo.watchers())));
  }

  @Test
  void discoveryLeavesWatchersUnknownWhenNoPreviousAndRemoteUnknown() {
    when(repositories.findByGithubId(99L)).thenReturn(Optional.empty());
    when(repositories.upsertKeepingTracking(any()))
        .thenAnswer(inv -> withId(inv.getArgument(0), 13L));

    apply.upsertDiscovered(observation(null), now);

    verify(repositories).upsertKeepingTracking(argThat(repo -> repo.watchers() == null));
  }

  @Test
  void discoveryKeepsNullWatchersWhenPreviousAlsoUnknown() {
    when(repositories.findByGithubId(99L)).thenReturn(Optional.of(repository(null)));
    when(repositories.upsertKeepingTracking(any()))
        .thenAnswer(inv -> withId(inv.getArgument(0), 13L));

    apply.upsertDiscovered(observation(null), now);

    verify(repositories).upsertKeepingTracking(argThat(repo -> repo.watchers() == null));
  }

  @Test
  void statsKeepsPreviousWatchersWhenMetricMissing() {
    when(repositories.findById(13L)).thenReturn(Optional.of(repository(11)));
    when(repositories.findHealth(13L))
        .thenReturn(
            Optional.of(
                new RepositoryHealthFacts(
                    null, false, false, false, false, true, true, true, false, true, true)));

    Map<Metric, Long> metrics = new EnumMap<>(Metric.class);
    metrics.put(Metric.CONTRIBUTORS, 3L);
    Snapshot snapshot =
        new Snapshot(
            now,
            true,
            metrics,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            observation(5L),
            List.of(),
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            0,
            List.of(),
            null,
            null);

    apply.applyStats(13L, snapshot);

    verify(repositories)
        .updateStats(
            eq(13L), any(), eq(10), eq(11), eq(2), eq(0), eq(3), any(), any(), any(), any(),
            eq(false));
    verify(repositories)
        .upsertHealth(
            eq(13L),
            argThat(facts ->
                facts.hasCodeOfConduct()
                    && facts.hasContributing()
                    && facts.hasSecurityPolicy()
                    && facts.hasPullRequestTemplate()
                    && facts.hasSocialPreview()));
  }

  @Test
  void statsStoresMeasuredZeroWatchers() {
    when(repositories.findById(13L)).thenReturn(Optional.of(repository(11)));
    when(repositories.findHealth(13L)).thenReturn(Optional.empty());

    Map<Metric, Long> metrics = new EnumMap<>(Metric.class);
    metrics.put(Metric.WATCHERS, 0L);
    metrics.put(Metric.CONTRIBUTORS, 3L);
    Snapshot snapshot =
        new Snapshot(
            now,
            true,
            metrics,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            observation(0L),
            List.of(),
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            0,
            List.of(),
            null,
            null);

    apply.applyStats(13L, snapshot);

    verify(repositories)
        .updateStats(
            eq(13L), any(), eq(10), eq(0), eq(2), eq(0), eq(3), any(), any(), any(), any(),
            eq(false));
  }

  @Test
  void organizationDiscoveryAndFetchedReleaseUpdateLastRelease() {
    when(repositories.findByGithubId(99L)).thenReturn(Optional.empty());
    when(repositories.upsertKeepingTracking(any()))
        .thenAnswer(inv -> withId(inv.getArgument(0), 13L));
    RepositoryObservation org =
        new RepositoryObservation(
            "99",
            "demo",
            "acme/demo",
            "d",
            false,
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            10L,
            1L,
            2L,
            0L,
            "https://github.com/acme/demo",
            now,
            now,
            now,
            new OwnerObservation("10", "acme", "Organization", null, null),
            List.of(),
            null,
            null);
    apply.upsertDiscovered(org, now);
    verify(owners).upsert(eq(10L), eq("acme"), eq(OwnerType.ORGANIZATION), eq(null), eq(null));

    when(repositories.findById(13L)).thenReturn(Optional.of(repository(11)));
    when(repositories.findHealth(13L)).thenReturn(Optional.empty());
    Snapshot fetched =
        new Snapshot(
            now,
            true,
            new EnumMap<>(Metric.class),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            observation(1L),
            List.of(),
            null,
            null,
            null,
            null,
            true,
            false,
            false,
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            true,
            0,
            List.of(),
            null,
            null);
    apply.applyStats(13L, fetched);
    verify(repositories).updateLastReleaseAt(13L, null);
  }

  @Test
  void discoveryRejectsMissingOwnerAndStatsRejectIdentityMismatch() {
    RepositoryObservation missingOwner =
        new RepositoryObservation(
            "99",
            "demo",
            "acme/demo",
            "d",
            false,
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            10L,
            1L,
            2L,
            0L,
            "https://github.com/acme/demo",
            now,
            now,
            now,
            null,
            List.of(),
            null,
            null);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> apply.upsertDiscovered(missingOwner, now))
        .isInstanceOf(IllegalArgumentException.class);

    apply.upsertOwnerFromObservation(observation(1L));
    org.mockito.Mockito.verify(owners, org.mockito.Mockito.atLeastOnce())
        .upsert(eq(10L), eq("acme"), eq(OwnerType.USER), eq(null), eq(null));

    when(repositories.findById(13L)).thenReturn(Optional.of(repository(11)));
    Snapshot mismatch =
        new Snapshot(
            now,
            true,
            new EnumMap<>(Metric.class),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            new RepositoryObservation(
                "100",
                "demo",
                "acme/demo",
                "d",
                false,
                "PUBLIC",
                "main",
                "Java",
                false,
                false,
                10L,
                1L,
                2L,
                0L,
                "https://github.com/acme/demo",
                now,
                now,
                now,
                observation(1L).owner(),
                List.of(),
                null,
                null),
            List.of(),
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            true,
            0,
            List.of(),
            null,
            null);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> apply.applyStats(13L, mismatch))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static Repository withId(Repository incoming, long id) {
    return new Repository(
        id,
        incoming.githubId(),
        incoming.ownerId(),
        incoming.name(),
        incoming.fullName(),
        incoming.description(),
        incoming.visibility(),
        incoming.defaultBranch(),
        incoming.language(),
        incoming.fork(),
        incoming.archived(),
        incoming.stars(),
        incoming.watchers(),
        incoming.forks(),
        incoming.openIssues(),
        incoming.contributors(),
        incoming.trackingEnabled(),
        incoming.githubCreatedAt(),
        incoming.githubUpdatedAt(),
        incoming.githubPushedAt(),
        incoming.lastCommitAt(),
        incoming.lastReleaseAt(),
        incoming.enrichedAt(),
        incoming.createdAt(),
        incoming.updatedAt());
  }

  private static Repository repository(Integer watchers) {
    Instant now = Instant.parse("2026-11-29T10:00:00Z");
    return new Repository(
        13L,
        99L,
        1L,
        "demo",
        "acme/demo",
        "d",
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        10,
        watchers,
        2,
        0,
        1,
        true,
        now,
        now,
        now,
        null,
        null,
        null,
        now,
        now);
  }

  private static RepositoryObservation observation(Long watchers) {
    return new RepositoryObservation(
        "99",
        "demo",
        "acme/demo",
        "d",
        false,
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        10L,
        watchers,
        2L,
        0L,
        "https://github.com/acme/demo",
        Instant.parse("2026-01-01T00:00:00Z"),
        Instant.parse("2026-11-29T10:00:00Z"),
        Instant.parse("2026-11-29T10:00:00Z"),
        new OwnerObservation("10", "acme", "User", null, null),
        List.of(),
        null,
        null);
  }
}
