package com.kholodilin.collector.service.collection;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.GitHubAuthenticationFailedException;
import com.kholodilin.collector.model.GitHubPermissionDeniedException;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryPage;
import com.kholodilin.collector.model.github.TrafficSeries;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

class AccessCheckCollectorTest {
  ObservationCheckpoint checkpoint = mock(ObservationCheckpoint.class);
  AssignedGithubSource github = mock(AssignedGithubSource.class);
  AccessCheckCollector collector = new AccessCheckCollector(checkpoint, github);
  CollectionContext context = new CollectionContext("rgm", 1);

  @BeforeEach
  void defaultPages() {
    when(github.maximumPages()).thenReturn(5);
  }

  private JobRequest accessJob(String ownerLogin) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.CHECK_GITHUB_ACCESS,
        new RepositoryTarget("1", "owner", "repo"),
        LocalDate.now(),
        1,
        new Parameters(ownerLogin, null, null, null, null, null),
        "rgm-results",
        Instant.now().plusSeconds(3600),
        new AuthorizationScope("ctx", "ref"));
  }

  private static RepositoryObservation.OwnerObservation owner(String login) {
    return new RepositoryObservation.OwnerObservation("1", login, "User", null, null);
  }

  private static RepositoryObservation repo(String id, String login) {
    return new RepositoryObservation(
        id,
        "r" + id,
        login + "/r" + id,
        null,
        false,
        "public",
        "main",
        null,
        false,
        false,
        0,
        0L,
        0,
        0,
        null,
        null,
        null,
        null,
        owner(login),
        List.of(),
        null,
        null);
  }

  private static RepositoryObservation repoWithoutOwner(String id) {
    return new RepositoryObservation(
        id,
        "r" + id,
        "x/r" + id,
        null,
        false,
        "public",
        "main",
        null,
        false,
        false,
        0,
        0L,
        0,
        0,
        null,
        null,
        null,
        null,
        null,
        List.of(),
        null,
        null);
  }

  @SuppressWarnings("unchecked")
  private void stubReposPage(RepositoryPage page) {
    when(checkpoint.get(
            eq(context),
            startsWith("access-check-repos:"),
            eq(RepositoryPage.class),
            ArgumentMatchers.<Supplier<RepositoryPage>>any()))
        .thenAnswer(invocation -> {
          Supplier<RepositoryPage> load = invocation.getArgument(3);
          return load.get();
        });
    when(github.accessibleRepositoriesPage(anyString(), any(), anyInt())).thenReturn(page);
  }

  @SuppressWarnings("unchecked")
  private void stubViewsOk() {
    when(checkpoint.get(
            eq(context),
            startsWith("access-check-views:"),
            eq(TrafficSeries.class),
            ArgumentMatchers.<Supplier<TrafficSeries>>any()))
        .thenAnswer(invocation -> {
          Supplier<TrafficSeries> load = invocation.getArgument(3);
          return load.get();
        });
    when(github.views(anyString(), any())).thenReturn(new TrafficSeries(List.of()));
  }

  @SuppressWarnings("unchecked")
  private void stubViewsThrow(RuntimeException error) {
    when(checkpoint.get(
            eq(context),
            startsWith("access-check-views:"),
            eq(TrafficSeries.class),
            ArgumentMatchers.<Supplier<TrafficSeries>>any()))
        .thenAnswer(invocation -> {
          Supplier<TrafficSeries> load = invocation.getArgument(3);
          return load.get();
        });
    when(github.views(anyString(), any())).thenThrow(error);
  }

  @Test
  void reportsNoReposWhenOwnerHasNone() {
    stubReposPage(new RepositoryPage(List.of(repo("9", "other")), false));
    CollectionDraft draft = new CollectionDraft();
    collector.collect(context, "rgm", accessJob("owner"), draft);
    assertThat(draft.accessCheck.outcome()).isEqualTo("NO_REPOS");
    assertThat(draft.accessCheck.reposChecked()).isZero();
    assertThat(draft.accessCheck.authenticated()).isTrue();
  }

  @Test
  void skipsRepositoriesWithoutOwner() {
    stubReposPage(new RepositoryPage(List.of(repoWithoutOwner("1")), false));
    CollectionDraft draft = new CollectionDraft();
    collector.collect(context, "rgm", accessJob("owner"), draft);
    assertThat(draft.accessCheck.outcome()).isEqualTo("NO_REPOS");
  }

  @Test
  void succeedsWhenTrafficProbesPass() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsOk();
    CollectionDraft draft = new CollectionDraft();
    collector.collect(context, "rgm", accessJob("owner"), draft);
    assertThat(draft.accessCheck.outcome()).isEqualTo("SUCCESS");
    assertThat(draft.accessCheck.reposChecked()).isEqualTo(1);
    assertThat(draft.accessCheck.trafficOk()).isEqualTo(1);
  }

  @Test
  void matchesOwnerLoginCaseInsensitivelyAcrossPages() {
    AtomicInteger page = new AtomicInteger();
    when(checkpoint.get(
            eq(context),
            startsWith("access-check-repos:"),
            eq(RepositoryPage.class),
            ArgumentMatchers.<Supplier<RepositoryPage>>any()))
        .thenAnswer(invocation -> {
          Supplier<RepositoryPage> load = invocation.getArgument(3);
          return load.get();
        });
    when(github.accessibleRepositoriesPage(anyString(), any(), anyInt()))
        .thenAnswer(invocation -> {
          int current = page.incrementAndGet();
          if (current == 1) {
            return new RepositoryPage(List.of(repo("1", "Other")), true);
          }
          return new RepositoryPage(List.of(repo("2", "OWNER")), false);
        });
    stubViewsOk();
    CollectionDraft draft = new CollectionDraft();
    collector.collect(context, "rgm", accessJob("owner"), draft);
    assertThat(draft.accessCheck.outcome()).isEqualTo("SUCCESS");
    assertThat(draft.accessCheck.reposChecked()).isEqualTo(1);
  }

  @Test
  void failsClosedWhenRepositoryPagesExhaustBudget() {
    when(github.maximumPages()).thenReturn(1);
    stubReposPage(new RepositoryPage(List.of(repo("1", "other")), true));
    CollectionDraft draft = new CollectionDraft();
    assertThatThrownBy(() -> collector.collect(context, "rgm", accessJob("owner"), draft))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void rejectsBadCredentialsImmediately() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsThrow(new GitHubAuthenticationFailedException());
    CollectionDraft draft = new CollectionDraft();
    collector.collect(context, "rgm", accessJob("owner"), draft);
    assertThat(draft.accessCheck.outcome()).isEqualTo("TOKEN_REJECTED");
    assertThat(draft.accessCheck.authenticated()).isFalse();
  }

  @Test
  void messageTextAloneDoesNotClassifyAsTokenRejected() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsThrow(new RuntimeException("Bad Credentials from GitHub"));
    CollectionDraft draft = new CollectionDraft();
    assertThatThrownBy(() -> collector.collect(context, "rgm", accessJob("owner"), draft))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Bad Credentials");
  }

  @Test
  void classifiesPermissionDeniedAsPartial() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsThrow(new GitHubPermissionDeniedException());
    CollectionDraft draft = new CollectionDraft();
    collector.collect(context, "rgm", accessJob("owner"), draft);
    assertThat(draft.accessCheck.outcome()).isEqualTo("PARTIAL");
    assertThat(draft.accessCheck.summary()).contains("Administration");
  }

  @Test
  void permissionMessageWithoutSemanticTypeIsRethrown() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsThrow(new RuntimeException("permission required"));
    CollectionDraft draft = new CollectionDraft();
    assertThatThrownBy(() -> collector.collect(context, "rgm", accessJob("owner"), draft))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("permission required");
  }

  @Test
  void rethrowsTemporaryUnavailability() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsThrow(new GitHubSourceUnavailableException());
    CollectionDraft draft = new CollectionDraft();
    assertThatThrownBy(() -> collector.collect(context, "rgm", accessJob("owner"), draft))
        .isInstanceOf(GitHubSourceUnavailableException.class);
  }

  @Test
  void treatsRateLimitAsIncompletePartial() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsThrow(new GitHubRateLimitedException(Instant.parse("2026-01-01T01:01:00Z")));
    CollectionDraft draft = new CollectionDraft();
    collector.collect(context, "rgm", accessJob("owner"), draft);
    assertThat(draft.accessCheck.outcome()).isEqualTo("PARTIAL");
    assertThat(draft.accessCheck.summary()).contains("incomplete");
  }

  @Test
  void rethrowsUnexpectedProbeFailures() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsThrow(new RuntimeException("connection reset"));
    CollectionDraft draft = new CollectionDraft();
    assertThatThrownBy(() -> collector.collect(context, "rgm", accessJob("owner"), draft))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("connection reset");
  }

  @Test
  void rethrowsWhenProbeFailureMessageIsNull() {
    stubReposPage(new RepositoryPage(List.of(repo("1", "owner")), false));
    stubViewsThrow(new RuntimeException());
    CollectionDraft draft = new CollectionDraft();
    assertThatThrownBy(() -> collector.collect(context, "rgm", accessJob("owner"), draft))
        .isInstanceOf(RuntimeException.class);
  }

  @Test
  void probesAtMostThreeOwnedRepositories() {
    List<RepositoryObservation> owned =
        List.of(repo("1", "owner"), repo("2", "owner"), repo("3", "owner"), repo("4", "owner"));
    stubReposPage(new RepositoryPage(owned, false));
    stubViewsOk();
    CollectionDraft draft = new CollectionDraft();
    collector.collect(context, "rgm", accessJob("owner"), draft);
    assertThat(draft.accessCheck.outcome()).isEqualTo("SUCCESS");
    assertThat(draft.accessCheck.reposChecked()).isEqualTo(3);
    verify(github, times(3)).views(anyString(), any());
  }
}
