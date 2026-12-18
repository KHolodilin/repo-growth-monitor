package com.kholodilin.collector.service.collection;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.integration.github.GitHubObservationMapper;
import com.kholodilin.collector.integration.github.GitHubSourceReader;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.QuotaIdentityUnclassifiedException;
import com.kholodilin.collector.repository.InMemoryObservationStore;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.net.URI;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AssignedTaskCollectionServiceTest {
  JsonMapper json = JsonMapper.builder().build();
  ExecutionSettings properties =
      new ExecutionSettings(
          URI.create("https://api.github.com"),
          Duration.ofMinutes(1),
          Duration.ofMillis(250),
          Duration.ofSeconds(10),
          5,
          5,
          5 * 1024 * 1024);
  GitHubSourceReader reader = mock(GitHubSourceReader.class);

  static GitHubObservationMapper observationMapper() {
    return new GitHubObservationMapper(
        new com.kholodilin.collector.integration.github.RepositoryObservationMapping(),
        new com.kholodilin.collector.integration.github.IssuePullObservationMapping(),
        new com.kholodilin.collector.integration.github.ContentObservationMapping(),
        new com.kholodilin.collector.integration.github.TrafficSearchObservationMapping());
  }

  AssignedGithubClient github =
      new AssignedGithubClient(reader, properties, observationMapper(), json);
  Map<String, String> fixtures = new ConcurrentHashMap<>();
  List<String> fetchedKeys = Collections.synchronizedList(new ArrayList<>());
  InMemoryObservationStore store;
  ObservationCheckpoint checkpoint;
  AssignedTaskCollectionService collector;
  CollectionContext context;

  static String repositoryJson(long id, long stars, long forks, long watchers) {
    return """
    {"id":%d,"name":"repo","full_name":"owner/repo","private":false,"fork":false,"archived":false,"stargazers_count":%d,"forks_count":%d,"subscribers_count":%d,"open_issues_count":0}
    """
        .formatted(id, stars, forks, watchers);
  }

  static String accessibleRepoJson(long id, String ownerLogin) {
    return """
    {"id":%d,"name":"r%d","full_name":"%s/r%d","private":false,"fork":false,"archived":false,"stargazers_count":0,"forks_count":0,"open_issues_count":0,"owner":{"id":%d,"login":"%s"}}
    """
        .formatted(id, id, ownerLogin, id, id, ownerLogin);
  }

  JobRequest job(TaskType type) {
    Parameters parameters =
        type == TaskType.SEARCH_QUERY
            ? new Parameters("spring", null, null, 50, null, null)
            : type == TaskType.TOPIC_WATCH
                ? new Parameters("topic:spring", "spring", null, 50, "stars", "desc")
                : new Parameters("spring", "spring", null, 50, "stars", "desc");
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.now(),
        1,
        parameters,
        "rgm-results",
        Instant.now().plusSeconds(3600),
        new AuthorizationScope("ctx", "ref"));
  }

  @BeforeEach
  void stubGithub() {
    fixtures.clear();
    fetchedKeys.clear();
    store = new InMemoryObservationStore(5 * 1024 * 1024, java.time.Clock.systemUTC());
    checkpoint = new ObservationCheckpoint(store, json);
    collector = newCollector(checkpoint, github);
    context = new CollectionContext("rgm", 1);
    reset(reader);
    when(reader.fetch(
            anyString(), any(), anyString(), anyString(), anyString(), any(), anyBoolean()))
        .thenAnswer(invocation -> {
          String key = invocation.getArgument(2);
          fetchedKeys.add(key);
          String value = fixtures.get(key);
          if (value == null) {
            boolean optional = invocation.getArgument(6);
            if (optional) return json.readTree("null");
            throw new IllegalStateException("Missing fixture: " + key);
          }
          return json.readTree(value);
        });
  }

  @Test
  void statsPreserveRealZerosAndCollectExactContributorsAndHealthObservations() {
    fixtures.put("repository", repositoryJson(202, 0, 0, 0));
    fixtures.put("contributors:1", "[]");
    fixtures.put("contributor-count", "{\"total\":0}");
    var snapshot = collector.collect(context, job(TaskType.STATS));
    assertThat(snapshot.metrics())
        .containsEntry(Metric.STARS, 0L)
        .containsEntry(Metric.CONTRIBUTORS, 0L);
    assertThat(snapshot.contributorLogins()).isEmpty();
    assertThat(snapshot.repository()).isNotNull();
    assertThat(snapshot.repository().githubId()).isEqualTo("202");
    assertThat(snapshot.securityPolicyPresent()).isFalse();
  }

  @Test
  void trafficKeepsMissingObservationsDistinctFromZero() {
    fixtures.put(
        "views",
        "{\"views\":[{\"timestamp\":\"2026-11-01T00:00:00Z\",\"count\":0,\"uniques\":0}]}");
    fixtures.put("clones", "{\"clones\":[]}");
    var day = collector.collect(context, job(TaskType.TRAFFIC)).traffic().getFirst();
    assertThat(day.views()).isZero();
    assertThat(day.clones()).isNull();
  }

  @Test
  void languagesRecordsByteSharesAndTreatsAnEmptyObjectAsSuccess() {
    fixtures.put("languages", "{\"Java\":100,\"Go\":40}");
    var snapshot = collector.collect(context, job(TaskType.LANGUAGES));
    assertThat(snapshot.languages().entries())
        .containsExactlyInAnyOrder(new LanguageBytes("Java", 100L), new LanguageBytes("Go", 40L));
    assertThat(fetchedKeys).containsExactly("languages");

    fixtures.put("languages", "{}");
    var empty = collector.collect(new CollectionContext("rgm", 2), job(TaskType.LANGUAGES));
    assertThat(empty.languages().isEmpty()).isTrue();
  }

  @Test
  void referrersAndPathsRemainSeparateTypedSources() {
    long jobId = 10;
    for (var type : List.of(TaskType.REFERRERS, TaskType.POPULAR_PATHS)) {
      fixtures.clear();
      fetchedKeys.clear();
      fixtures.put(
          "sources",
          type == TaskType.REFERRERS
              ? "[{\"referrer\":\"example.com\",\"count\":12,\"uniques\":7}]"
              : "[{\"path\":\"/owner/repo/issues\",\"title\":\"Issues\",\"count\":12,\"uniques\":7}]");
      var source =
          collector.collect(new CollectionContext("rgm", jobId++), job(type)).sources().getFirst();
      assertThat(source.views()).isEqualTo(12);
      assertThat(source.visitors()).isEqualTo(7);
    }
  }

  @Test
  void growthProducesRawObservationsForProductOwnedDetection() {
    fixtures.put("repository", repositoryJson(202, 10, 2, 0));
    fixtures.put("contributors:1", "[]");
    fixtures.put("contributor-count", "{\"total\":0}");
    fixtures.put("issues:1", "[]");
    fixtures.put("pulls:1", "[]");
    fixtures.put("releases:1", "[]");
    var snapshot = collector.collect(context, job(TaskType.GROWTH_EVENTS));
    assertThat(snapshot.repository()).isNotNull();
    assertThat(snapshot.issues()).isEmpty();
    assertThat(snapshot.pulls()).isEmpty();
    assertThat(snapshot.releases()).isEmpty();
    assertThat(snapshot.contributors()).isEmpty();
    assertThat(snapshot.events()).isEmpty();
  }

  @Test
  void searchAndTopicsConfirmAnAbsentRankWithoutColdEnrichment() {
    long jobId = 20;
    for (var type : List.of(TaskType.SEARCH_QUERY, TaskType.TOPIC_WATCH)) {
      fixtures.clear();
      fetchedKeys.clear();
      fixtures.put("search", "{\"total_count\":0,\"incomplete_results\":false,\"items\":[]}");
      fixtures.put("search-confirmation", fixtures.get("search"));
      var snapshot = collector.collect(new CollectionContext("rgm", jobId++), job(type));
      assertThat(snapshot.totalResults()).isZero();
      assertThat(snapshot.trackedPosition()).isNull();
      assertThat(fetchedKeys).containsExactly("search", "search-confirmation");
      assertThat(snapshot.publicScopeVerified()).isFalse();
    }
  }

  private AssignedTaskCollectionService newCollector(
      ObservationCheckpoint checkpoint, AssignedGithubClient github) {
    return newCollector(checkpoint, github, properties);
  }

  private static AssignedTaskCollectionService newCollector(
      ObservationCheckpoint checkpoint, AssignedGithubClient github, ExecutionSettings settings) {
    RepositoryCoreCollector core = new RepositoryCoreCollector(checkpoint, github, null, null);
    StatsTaskCollector stats = new StatsTaskCollector(checkpoint, github, core);
    GrowthEventsTaskCollector growth = new GrowthEventsTaskCollector(checkpoint, github, core);
    DiscoveryTaskCollector discovery = new DiscoveryTaskCollector(checkpoint, github);
    AccessCheckCollector access = new AccessCheckCollector(checkpoint, github);
    TrafficTaskCollector traffic = new TrafficTaskCollector(checkpoint, github);
    LanguagesTaskCollector languages = new LanguagesTaskCollector(checkpoint, github);
    PopularSourcesTaskCollector popular = new PopularSourcesTaskCollector(checkpoint, github);
    SearchTaskCollector searches = new SearchTaskCollector(checkpoint, github, null);
    CollectionSnapshotAssembler assembler = new CollectionSnapshotAssembler(checkpoint);
    TaskTypeDispatcher dispatcher = new TaskTypeDispatcher();
    dispatcher
        .put(TaskType.STATS, stats::collect)
        .put(TaskType.GROWTH_EVENTS, growth::collect)
        .put(TaskType.DISCOVER_REPOSITORIES, discovery::collect)
        .put(TaskType.CHECK_GITHUB_ACCESS, access::collect)
        .put(TaskType.TRAFFIC, traffic::collect)
        .put(TaskType.LANGUAGES, languages::collect)
        .put(TaskType.REFERRERS, popular::collect)
        .put(TaskType.POPULAR_PATHS, popular::collect)
        .put(TaskType.SEARCH_QUERY, searches::collect)
        .put(TaskType.TOPIC_WATCH, searches::collect)
        .requireComplete();
    return new AssignedTaskCollectionService(assembler, dispatcher, settings);
  }

  @Test
  void incompleteSearchNeverBecomesAFalseMissingRank() {
    var store = new InMemoryObservationStore(5 * 1024 * 1024, java.time.Clock.systemUTC());
    var local = newCollector(new ObservationCheckpoint(store, json), github);
    fixtures.put("search", "{\"total_count\":50,\"incomplete_results\":true,\"items\":[]}");
    assertThatThrownBy(() -> local.collect(context, job(TaskType.SEARCH_QUERY)))
        .isInstanceOf(IncompleteObservationException.class);
    assertThat(store.find(1, "search")).isEmpty();
  }

  @Test
  void discoveryOnlyReturnsAssignedOwnerAndNeverInventsAnIndependentSchedule() {
    fixtures.put(
        "accessible-repositories:1",
        "[%s,%s]".formatted(accessibleRepoJson(1, "owner"), accessibleRepoJson(2, "another")));
    var snapshot = collector.collect(context, job(TaskType.DISCOVER_REPOSITORIES));
    assertThat(snapshot.discoveredRepositories()).hasSize(1);
    assertThat(fetchedKeys).containsExactly("accessible-repositories:1");
  }

  @Test
  void discoveryWithoutRepositoryReturnsAllAccessibleRepositories() {
    fixtures.put(
        "accessible-repositories:1",
        "[%s,%s]".formatted(accessibleRepoJson(1, "owner"), accessibleRepoJson(2, "another")));
    var base = job(TaskType.DISCOVER_REPOSITORIES);
    var request =
        new JobRequest(
            VERSION,
            base.requestId(),
            base.jobId(),
            base.attemptId(),
            base.type(),
            null,
            base.businessDate(),
            1,
            base.parameters(),
            base.destinationRef(),
            base.deadlineAt(),
            base.authorization());
    var snapshot = collector.collect(context, request);
    assertThat(snapshot.discoveredRepositories()).hasSize(2);
    assertThat(fetchedKeys).containsExactly("accessible-repositories:1");
  }

  @Test
  void explicitlyPublishedSearchRequestsOnlyPublicResultsAndRequiresProof() {
    fixtures.put(
        "search",
        "{\"total_count\":1,\"items\":[{\"id\":202,\"private\":false,\"full_name\":\"owner/repo\",\"stargazers_count\":1,\"forks_count\":0}]}");
    var base = job(TaskType.SEARCH_QUERY);
    var published =
        new JobRequest(
            VERSION,
            base.requestId(),
            base.jobId(),
            base.attemptId(),
            base.type(),
            base.repository(),
            base.businessDate(),
            1,
            new Parameters("spring", null, null, 50, null, null, true),
            base.destinationRef(),
            base.deadlineAt(),
            base.authorization());
    assertThat(collector.collect(context, published).publicScopeVerified()).isTrue();
    AtomicInteger searchCalls = new AtomicInteger();
    when(reader.fetch(
            anyString(),
            eq(published),
            eq("search"),
            anyString(),
            anyString(),
            any(),
            anyBoolean()))
        .thenAnswer(invocation -> {
          searchCalls.incrementAndGet();
          String path = invocation.getArgument(4);
          assertThat(path).contains("is%3Apublic");
          return json.readTree(fixtures.get("search"));
        });
    collector.collect(new CollectionContext("rgm", 2), published);
    assertThat(searchCalls.get()).isEqualTo(1);
  }

  @Test
  void searchUsesBestMatchWhileTopicsKeepExplicitSort() {
    fixtures.put(
        "search",
        "{\"total_count\":1,\"items\":[{\"id\":202,\"private\":false,\"full_name\":\"owner/repo\",\"stargazers_count\":1,\"forks_count\":0}]}");
    List<String> searchPaths = new ArrayList<>();
    when(reader.fetch(
            anyString(), any(), eq("search"), anyString(), anyString(), any(), anyBoolean()))
        .thenAnswer(invocation -> {
          searchPaths.add(invocation.getArgument(4));
          return json.readTree(fixtures.get("search"));
        });
    collector.collect(context, job(TaskType.SEARCH_QUERY));
    assertThat(searchPaths)
        .allMatch(path -> path.startsWith("/search/repositories?") && !path.contains("sort="));
    searchPaths.clear();
    collector.collect(new CollectionContext("rgm", 3), job(TaskType.TOPIC_WATCH));
    assertThat(searchPaths)
        .allMatch(path -> path.contains("sort=stars") && path.contains("order=desc"));
  }

  @Test
  void checkpointedRepositoryIsNotRefetchedWhenLaterObservationFailsAndRetries() {
    fixtures.put("repository", repositoryJson(202, 1, 0, 0));
    fixtures.put("contributors:1", "[]");
    fixtures.put("contributor-count", "{\"total\":0}");
    AtomicInteger repositoryFetches = new AtomicInteger();
    when(reader.fetch(
            anyString(), any(), eq("repository"), anyString(), anyString(), any(), anyBoolean()))
        .thenAnswer(invocation -> {
          repositoryFetches.incrementAndGet();
          return json.readTree(fixtures.get("repository"));
        });
    when(reader.fetch(
            anyString(),
            any(),
            eq("social-preview"),
            anyString(),
            anyString(),
            any(),
            anyBoolean()))
        .thenThrow(new RuntimeException("graphql down"))
        .thenReturn(json.readTree("{\"data\":{\"repository\":{}}}"));

    assertThatThrownBy(() -> collector.collect(context, job(TaskType.STATS)))
        .hasMessageContaining("graphql down");
    var snapshot = collector.collect(context, job(TaskType.STATS));
    assertThat(snapshot.metrics()).containsEntry(Metric.STARS, 1L);
    assertThat(repositoryFetches.get()).isEqualTo(1);
  }

  private static String fullContributorPage(int fromId) {
    StringBuilder page = new StringBuilder("[");
    for (int i = 0; i < 100; i++) {
      if (i > 0) page.append(',');
      int id = fromId + i;
      page.append("{\"login\":\"u").append(id).append("\",\"id\":").append(id).append('}');
    }
    return page.append(']').toString();
  }

  private AssignedTaskCollectionService collectorWithMaxPages(int maximumPages) {
    var settings =
        new ExecutionSettings(
            URI.create("https://api.github.com"),
            Duration.ofMinutes(1),
            Duration.ofMillis(250),
            Duration.ofSeconds(10),
            5,
            maximumPages,
            5 * 1024 * 1024);
    return newCollector(
        checkpoint,
        new AssignedGithubClient(reader, settings, observationMapper(), json),
        settings);
  }

  @Test
  void shortContributorPageStopsBeforePageBudget() {
    fixtures.put("repository", repositoryJson(202, 1, 0, 0));
    fixtures.put("contributors:1", "[{\"login\":\"only\",\"id\":1}]");
    fixtures.put("contributor-count", "{\"total\":1}");
    var snapshot = collector.collect(context, job(TaskType.STATS));
    assertThat(snapshot.contributorLogins()).containsExactly("only");
    assertThat(fetchedKeys).doesNotContain("contributors:2");
  }

  @Test
  void fullContributorPageContinuesWithinPageBudget() {
    fixtures.put("repository", repositoryJson(202, 1, 0, 0));
    fixtures.put("contributors:1", fullContributorPage(0));
    fixtures.put("contributors:2", "[{\"login\":\"tail\",\"id\":200}]");
    fixtures.put("contributor-count", "{\"total\":101}");
    var snapshot = collector.collect(context, job(TaskType.STATS));
    assertThat(snapshot.contributorLogins()).contains("u0", "tail");
    assertThat(fetchedKeys).contains("contributors:1", "contributors:2");
  }

  @Test
  void exhaustedContributorBudgetWithFullLastPageDropsLogins() {
    var local = collectorWithMaxPages(1);
    fixtures.put("repository", repositoryJson(202, 1, 0, 0));
    fixtures.put("contributors:1", fullContributorPage(0));
    fixtures.put("contributor-count", "{\"total\":100}");
    var snapshot = local.collect(context, job(TaskType.STATS));
    assertThat(snapshot.contributorLogins()).isNull();
    assertThat(snapshot.contributors()).hasSize(100);
    assertThat(fetchedKeys).doesNotContain("contributors:2");
  }

  @Test
  void exhaustedContributorBudgetWithShortLastPageKeepsLogins() {
    var local = collectorWithMaxPages(1);
    fixtures.put("repository", repositoryJson(202, 1, 0, 0));
    fixtures.put("contributors:1", "[{\"login\":\"a\",\"id\":1},{\"login\":\"b\",\"id\":2}]");
    fixtures.put("contributor-count", "{\"total\":2}");
    var snapshot = local.collect(context, job(TaskType.STATS));
    assertThat(snapshot.contributorLogins()).containsExactly("a", "b");
  }

  @Test
  void shortDiscoveryPageCompletesWithoutIncomplete() {
    fixtures.put("accessible-repositories:1", "[%s]".formatted(accessibleRepoJson(1, "owner")));
    var snapshot = collector.collect(context, job(TaskType.DISCOVER_REPOSITORIES));
    assertThat(snapshot.discoveredRepositories()).hasSize(1);
    assertThat(fetchedKeys).containsExactly("accessible-repositories:1");
  }

  @Test
  void fullDiscoveryPageContinuesWithinPageBudget() {
    StringBuilder page1 = new StringBuilder("[");
    for (int i = 0; i < 100; i++) {
      if (i > 0) page1.append(',');
      page1.append(accessibleRepoJson(i, i == 0 ? "owner" : "other"));
    }
    page1.append(']');
    fixtures.put("accessible-repositories:1", page1.toString());
    fixtures.put("accessible-repositories:2", "[%s]".formatted(accessibleRepoJson(200, "owner")));
    var snapshot = collector.collect(context, job(TaskType.DISCOVER_REPOSITORIES));
    assertThat(snapshot.discoveredRepositories()).hasSize(2);
    assertThat(fetchedKeys)
        .containsExactly("accessible-repositories:1", "accessible-repositories:2");
  }

  @Test
  void exhaustedDiscoveryBudgetWithFullLastPageIsIncomplete() {
    var local = collectorWithMaxPages(1);
    StringBuilder page = new StringBuilder("[");
    for (int i = 0; i < 100; i++) {
      if (i > 0) page.append(',');
      page.append(accessibleRepoJson(i, "owner"));
    }
    page.append(']');
    fixtures.put("accessible-repositories:1", page.toString());
    assertThatThrownBy(() -> local.collect(context, job(TaskType.DISCOVER_REPOSITORIES)))
        .isInstanceOf(IncompleteObservationException.class);
    assertThat(fetchedKeys).containsExactly("accessible-repositories:1");
  }

  @Test
  void exhaustedDiscoveryBudgetWithShortLastPageCompletes() {
    var local = collectorWithMaxPages(1);
    fixtures.put(
        "accessible-repositories:1",
        "[%s,%s]".formatted(accessibleRepoJson(1, "owner"), accessibleRepoJson(2, "other")));
    var snapshot = local.collect(context, job(TaskType.DISCOVER_REPOSITORIES));
    assertThat(snapshot.discoveredRepositories()).hasSize(1);
  }

  @Test
  void discoveryCheckpointReusesFullPageWithoutRefetch() {
    var local = collectorWithMaxPages(2);
    StringBuilder page1 = new StringBuilder("[");
    for (int i = 0; i < 100; i++) {
      if (i > 0) page1.append(',');
      page1.append(accessibleRepoJson(i, "owner"));
    }
    page1.append(']');
    fixtures.put("accessible-repositories:1", page1.toString());
    fixtures.put("accessible-repositories:2", "[%s]".formatted(accessibleRepoJson(200, "owner")));
    AtomicInteger page2 = new AtomicInteger();
    when(reader.fetch(
            anyString(),
            any(),
            eq("accessible-repositories:2"),
            anyString(),
            anyString(),
            any(),
            anyBoolean()))
        .thenAnswer(invocation -> {
          if (page2.getAndIncrement() == 0) throw new RuntimeException("page2 down");
          return json.readTree(fixtures.get("accessible-repositories:2"));
        });
    assertThatThrownBy(() -> local.collect(context, job(TaskType.DISCOVER_REPOSITORIES)))
        .hasMessageContaining("page2 down");
    assertThat(store.find(1, "accessible-repositories:1")).isPresent();
    var snapshot = local.collect(context, job(TaskType.DISCOVER_REPOSITORIES));
    assertThat(snapshot.discoveredRepositories()).hasSizeGreaterThan(1);
    assertThat(page2.get()).isEqualTo(2);
    assertThat(fetchedKeys.stream().filter("accessible-repositories:1"::equals).count())
        .isEqualTo(1);
  }

  @Test
  void contributorPagesAreCheckpointedSeparatelyAndResumeWithoutRefetch() {
    fixtures.put("repository", repositoryJson(202, 1, 0, 0));
    StringBuilder page1 = new StringBuilder("[");
    for (int i = 0; i < 100; i++) {
      if (i > 0) page1.append(',');
      page1.append("{\"login\":\"u").append(i).append("\",\"id\":").append(i).append('}');
    }
    page1.append(']');
    fixtures.put("contributors:1", page1.toString());
    fixtures.put("contributors:2", "[{\"login\":\"z\",\"id\":200}]");
    fixtures.put("contributor-count", "{\"total\":101}");

    AtomicInteger page2 = new AtomicInteger();
    when(reader.fetch(
            anyString(),
            any(),
            eq("contributors:2"),
            anyString(),
            anyString(),
            any(),
            anyBoolean()))
        .thenAnswer(invocation -> {
          if (page2.getAndIncrement() == 0) throw new RuntimeException("page2 down");
          return json.readTree(fixtures.get("contributors:2"));
        });

    assertThatThrownBy(() -> collector.collect(context, job(TaskType.STATS)))
        .hasMessageContaining("page2 down");
    assertThat(store.find(1, "contributors:1")).isPresent();
    assertThat(store.find(1, "contributors:2")).isEmpty();

    var snapshot = collector.collect(context, job(TaskType.STATS));
    assertThat(snapshot.contributorLogins()).contains("u0", "z");
    assertThat(page2.get()).isEqualTo(2);
    assertThat(fetchedKeys.stream().filter("contributors:1"::equals).count()).isEqualTo(1);
  }

  private JobRequest accessCheckJob(String ownerLogin) {
    var base = job(TaskType.CHECK_GITHUB_ACCESS);
    return new JobRequest(
        VERSION,
        base.requestId(),
        base.jobId(),
        base.attemptId(),
        base.type(),
        base.repository(),
        base.businessDate(),
        1,
        new Parameters(ownerLogin, null, null, null, null, null),
        base.destinationRef(),
        base.deadlineAt(),
        base.authorization());
  }

  @Test
  void accessCheckReportsNoReposWhenOwnerHasNone() {
    fixtures.put("accessible-repositories:1", "[%s]".formatted(accessibleRepoJson(9, "other")));
    var snapshot = collector.collect(context, accessCheckJob("owner"));
    assertThat(snapshot.accessCheck().outcome()).isEqualTo("NO_REPOS");
    assertThat(snapshot.accessCheck().reposChecked()).isZero();
  }

  @Test
  void accessCheckSucceedsWhenTrafficProbesPass() {
    fixtures.put("accessible-repositories:1", "[%s]".formatted(accessibleRepoJson(1, "owner")));
    fixtures.put("views", "{\"views\":[]}");
    var snapshot = collector.collect(context, accessCheckJob("owner"));
    assertThat(snapshot.accessCheck().outcome()).isEqualTo("SUCCESS");
    assertThat(snapshot.accessCheck().reposChecked()).isEqualTo(1);
    assertThat(snapshot.accessCheck().trafficOk()).isEqualTo(1);
  }

  @Test
  void accessCheckClassifiesPermissionDeniedAsPartial() {
    fixtures.put("accessible-repositories:1", "[%s]".formatted(accessibleRepoJson(1, "owner")));
    when(reader.fetch(
            anyString(), any(), eq("views"), anyString(), anyString(), any(), anyBoolean()))
        .thenThrow(new com.kholodilin.collector.model.GitHubPermissionDeniedException());
    var snapshot = collector.collect(context, accessCheckJob("owner"));
    assertThat(snapshot.accessCheck().outcome()).isEqualTo("PARTIAL");
    assertThat(snapshot.accessCheck().summary()).contains("Administration");
  }

  @Test
  void accessCheckRejectsBadCredentialsImmediately() {
    fixtures.put("accessible-repositories:1", "[%s]".formatted(accessibleRepoJson(1, "owner")));
    when(reader.fetch(
            anyString(), any(), eq("views"), anyString(), anyString(), any(), anyBoolean()))
        .thenThrow(new com.kholodilin.collector.model.GitHubAuthenticationFailedException());
    var snapshot = collector.collect(context, accessCheckJob("owner"));
    assertThat(snapshot.accessCheck().outcome()).isEqualTo("TOKEN_REJECTED");
    assertThat(snapshot.accessCheck().authenticated()).isFalse();
  }

  @Test
  void accessCheckTreatsRateLimitAsIncompletePartial() {
    fixtures.put("accessible-repositories:1", "[%s]".formatted(accessibleRepoJson(1, "owner")));
    when(reader.fetch(
            anyString(), any(), eq("views"), anyString(), anyString(), any(), anyBoolean()))
        .thenThrow(new GitHubRateLimitedException(Instant.parse("2026-01-01T01:01:00Z")));
    var snapshot = collector.collect(context, accessCheckJob("owner"));
    assertThat(snapshot.accessCheck().outcome()).isEqualTo("PARTIAL");
    assertThat(snapshot.accessCheck().summary()).contains("incomplete");
  }

  @Test
  void softDeferExceptionsRethrowWithoutWrapping() {
    TaskTypeDispatcher dispatcher = mock(TaskTypeDispatcher.class);
    CollectionSnapshotAssembler assembler = mock(CollectionSnapshotAssembler.class);
    AssignedTaskCollectionService service =
        new AssignedTaskCollectionService(assembler, dispatcher, properties);
    JobRequest request = job(TaskType.STATS);
    doThrow(new QuotaIdentityUnclassifiedException("local-existing-token", "STATS"))
        .when(dispatcher)
        .dispatch(any(), anyString(), any(), any());
    assertThatThrownBy(() -> service.collect(context, request))
        .isInstanceOf(QuotaIdentityUnclassifiedException.class)
        .extracting(error -> ((QuotaIdentityUnclassifiedException) error).code())
        .isEqualTo(QuotaIdentityUnclassifiedException.CODE);

    doThrow(new CredentialUnavailableException(CredentialUnavailableException.BUDGET_DENIED))
        .when(dispatcher)
        .dispatch(any(), anyString(), any(), any());
    assertThatThrownBy(() -> service.collect(context, request))
        .isInstanceOf(CredentialUnavailableException.class)
        .extracting(error -> ((CredentialUnavailableException) error).code())
        .isEqualTo(CredentialUnavailableException.BUDGET_DENIED);

    doThrow(new GitHubRateLimitedException(Instant.parse("2026-12-18T12:00:00Z")))
        .when(dispatcher)
        .dispatch(any(), anyString(), any(), any());
    assertThatThrownBy(() -> service.collect(context, request))
        .isInstanceOf(GitHubRateLimitedException.class);
  }
}
