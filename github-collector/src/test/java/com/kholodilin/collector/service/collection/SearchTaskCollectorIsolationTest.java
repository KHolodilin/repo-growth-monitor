package com.kholodilin.collector.service.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.integration.github.PublicSearchShare;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.service.ObservationCheckpoint;
import com.kholodilin.collector.service.SharedObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SearchTaskCollectorIsolationTest {

  private ObservationCheckpoint checkpoint;
  private AssignedGithubSource github;
  private SharedObservationRegistry shared;
  private SearchTaskCollector collector;
  private final AtomicInteger fetches = new AtomicInteger();

  @BeforeEach
  void setUp() {
    checkpoint = mock(ObservationCheckpoint.class);
    when(checkpoint.get(any(), anyString(), eq(SearchObservation.class), any()))
        .thenAnswer(invocation -> invocation.<Supplier<SearchObservation>>getArgument(3).get());
    github = mock(AssignedGithubSource.class);
    shared = new SharedObservationRegistry(Clock.systemUTC(), Duration.ofMinutes(5));
    collector = new SearchTaskCollector(checkpoint, github, shared);
    fetches.set(0);
  }

  @Test
  void privateHitIsNotSharedAndIsNotStoredAsAPublicRank() {
    assertUnverifiedHitIsDropped(false);
  }

  @Test
  void unknownVisibilityOfTheTrackedRepositoryIsNotSharedOrRanked() {
    when(github.search(anyString(), any(), anyString()))
        .thenAnswer(invocation -> page(false, false));
    CollectionDraft first = collect(job("ctx-a", "pat-a", true));
    CollectionDraft second = collect(job("ctx-b", "pat-b", true));

    assertThat(fetches).hasValue(2);
    assertThat(first.rankings).isEmpty();
    assertThat(second.rankings).isEmpty();
    assertThat(first.trackedPosition).isNull();
    assertThat(first.publicScopeVerified).isFalse();
  }

  @Test
  void verifiedPublicPageIsSharedAcrossCredentials() {
    when(github.search(anyString(), any(), anyString())).thenAnswer(invocation -> page(true, true));
    CollectionDraft first = collect(job("ctx-a", "pat-a", true));
    CollectionDraft second = collect(job("ctx-b", "pat-b", true));

    assertThat(fetches).hasValue(1);
    assertThat(first.rankings).extracting("githubId").containsExactly("1000", "2000");
    assertThat(second.rankings).extracting("githubId").containsExactly("1000", "2000");
    assertThat(first.publicScopeVerified).isTrue();
    assertThat(second.publicScopeVerified).isTrue();
  }

  @Test
  void incompleteFirstPageIsNotStoredWhenHistorySaysNotInTop() {
    when(github.search(anyString(), any(), anyString()))
        .thenReturn(new SearchObservation(50, true, List.of(), null, true));

    assertThatThrownBy(() -> collect(job("ctx-a", "pat-a", true)))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void privateScopeDoesNotReuseAnotherClientsPage() {
    when(github.search(anyString(), any(), anyString())).thenAnswer(invocation -> page(true, true));
    collect(job("ctx-a", "pat-a", false));
    collect(job("ctx-b", "pat-b", false));

    assertThat(fetches).hasValue(2);
  }

  @Test
  void privateScopeDoesNotCallTheCrossCollectorShare() {
    AtomicInteger shareCalls = new AtomicInteger();
    PublicSearchShare share =
        (origin, key, fetch) -> {
          shareCalls.incrementAndGet();
          return fetch.get();
        };
    collector = new SearchTaskCollector(checkpoint, github, shared, share);
    when(github.search(anyString(), any(), anyString())).thenAnswer(invocation -> page(true, true));

    collect(job("ctx-a", "pat-a", false));
    collect(job("ctx-b", "pat-b", false));

    assertThat(shareCalls).hasValue(0);
    assertThat(fetches).hasValue(2);
  }

  @Test
  void samePublicQueryIsOneFetchAcrossCollectors() {
    when(github.search(anyString(), any(), anyString())).thenAnswer(invocation -> page(true, true));
    PublicSearchShare share = new RememberingShare();
    SearchTaskCollector first = new SearchTaskCollector(checkpoint, github, registry(), share);
    SearchTaskCollector second = new SearchTaskCollector(checkpoint, github, registry(), share);

    collect(first, job("ctx-a", "pat-a", true, "s-0", "1000"));
    collect(second, job("ctx-b", "pat-b", true, "s-0", "2000"));

    assertThat(fetches).hasValue(1);
  }

  @Test
  void differentPublicQueriesEachFetchOnce() {
    when(github.search(anyString(), any(), anyString())).thenAnswer(invocation -> page(true, true));
    PublicSearchShare share = new RememberingShare();
    SearchTaskCollector first = new SearchTaskCollector(checkpoint, github, registry(), share);
    SearchTaskCollector second = new SearchTaskCollector(checkpoint, github, registry(), share);

    collect(first, job("ctx-a", "pat-a", true, "s-0", "1000"));
    collect(second, job("ctx-b", "pat-b", true, "s-1", "1000"));

    assertThat(fetches).hasValue(2);
  }

  private void assertUnverifiedHitIsDropped(boolean knownPublic) {
    when(github.search(anyString(), any(), anyString()))
        .thenAnswer(invocation -> page(true, knownPublic));
    CollectionDraft first = collect(job("ctx-a", "pat-a", true));
    CollectionDraft second = collect(job("ctx-b", "pat-b", true));

    assertThat(fetches).hasValue(2);
    assertThat(first.rankings).extracting("githubId").containsExactly("1000");
    assertThat(first.rankings).allMatch(row -> row.knownPublic());
    assertThat(second.rankings).extracting("githubId").containsExactly("1000");
    assertThat(first.publicScopeVerified).isFalse();
    assertThat(second.publicScopeVerified).isFalse();
  }

  private SearchObservation page(boolean trackedPublic, boolean secondHitPublic) {
    fetches.incrementAndGet();
    boolean allPublic = trackedPublic && secondHitPublic;
    return new SearchObservation(
        2,
        false,
        List.of(hit("1000", "o/tracked", trackedPublic), hit("2000", "o/other", secondHitPublic)),
        null,
        allPublic);
  }

  private static SearchObservation.Hit hit(String id, String name, boolean knownPublic) {
    return new SearchObservation.Hit(
        id, name, "o", 1, 0, "Java", null, null, null, null, null, knownPublic);
  }

  private CollectionDraft collect(JobRequest job) {
    return collect(collector, job);
  }

  private CollectionDraft collect(SearchTaskCollector target, JobRequest job) {
    CollectionDraft draft = new CollectionDraft();
    target.collect(
        new CollectionContext("https://api.github.com", fetches.get() + 1), "rgm", job, draft);
    return draft;
  }

  private static SharedObservationRegistry registry() {
    return new SharedObservationRegistry(Clock.systemUTC(), Duration.ofMinutes(5));
  }

  private static JobRequest job(String context, String credential, boolean publicOnly) {
    return job(context, credential, publicOnly, "stars:>1", "1000");
  }

  private static JobRequest job(
      String context, String credential, boolean publicOnly, String query, String githubId) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.SEARCH_QUERY,
        new RepositoryTarget(githubId, "o", "public"),
        LocalDate.parse("2026-12-17"),
        1L,
        new Parameters(query, null, null, 50, "stars", "desc", publicOnly, false),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        new AuthorizationScope(context, credential));
  }

  /** Stand-in for the backend page store shared by two collector processes. */
  private static final class RememberingShare implements PublicSearchShare {
    private final ConcurrentHashMap<String, SearchObservation> pages = new ConcurrentHashMap<>();

    @Override
    public SearchObservation load(
        String origin, String observationKey, Supplier<SearchObservation> fetch) {
      SearchObservation existing = pages.get(observationKey);
      if (existing != null) {
        return existing;
      }
      SearchObservation loaded = fetch.get();
      if (loaded.allPublic()) {
        pages.putIfAbsent(observationKey, loaded);
      }
      return pages.getOrDefault(observationKey, loaded);
    }
  }
}
