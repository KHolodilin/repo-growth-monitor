package com.kholodilin.repogrowth.search.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.search.model.SearchResult;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RepositoryEnricherTest {

  @Mock CatalogSnapshotApply catalog;
  @Mock ActivityClassifier activityClassifier;

  private final Instant now = Instant.parse("2026-09-23T06:00:00Z");
  private RepositoryEnricher enricher;

  @BeforeEach
  void setUp() {
    enricher = new RepositoryEnricher(catalog, activityClassifier);
  }

  @Test
  void fromRankingUsesFallbackOwnerAndUrl() {
    when(activityClassifier.classify(any())).thenReturn(ActivityStatus.ACTIVE);
    when(catalog.findByGithubId(9L)).thenReturn(Optional.empty());
    RankedRepository item =
        new RankedRepository(
            "9", "acme/demo", 2, 3, 1, "", "Java", "desc", null, now, now, now, true);
    SearchResult result = enricher.fromRanking(4L, 2, item);
    assertThat(result.owner()).isEmpty();
    assertThat(result.htmlUrl()).isEqualTo("https://github.com/acme/demo");
    assertThat(result.activityStatus()).isEqualTo(ActivityStatus.ACTIVE);
    assertThat(result.watchers()).isZero();
  }

  @Test
  void fromRankingPrefersTheEnrichedRepositoryCache() {
    Repository cached = repository(now.minus(Duration.ofHours(1)));
    when(activityClassifier.classify(any())).thenReturn(ActivityStatus.ACTIVE);
    when(catalog.findByGithubId(9L)).thenReturn(Optional.of(cached));
    when(activityClassifier.classify(eq(false), eq(cached.activityAt())))
        .thenReturn(ActivityStatus.LOW_ACTIVITY);

    SearchResult result = enricher.fromRanking(4L, 2, item());

    assertThat(result.fullName()).isEqualTo("acme/demo");
    assertThat(result.owner()).isEqualTo("acme");
    assertThat(result.stars()).isEqualTo(21);
    assertThat(result.watchers()).isEqualTo(2);
    assertThat(result.forks()).isEqualTo(4);
    assertThat(result.contributors()).isEqualTo(7);
    assertThat(result.description()).isEqualTo("cached");
    assertThat(result.activityStatus()).isEqualTo(ActivityStatus.LOW_ACTIVITY);
    assertThat(result.metadataUpdatedAt()).isEqualTo(cached.enrichedAt());
  }

  @Test
  void fromRankingIgnoresACachedRepositoryThatWasNeverEnriched() {
    when(activityClassifier.classify(any())).thenReturn(ActivityStatus.ACTIVE);
    when(catalog.findByGithubId(9L)).thenReturn(Optional.of(repository(null)));

    SearchResult result = enricher.fromRanking(4L, 2, item());

    assertThat(result.stars()).isEqualTo(3);
    assertThat(result.contributors()).isZero();
    assertThat(result.description()).isEqualTo("desc");
    assertThat(result.metadataUpdatedAt()).isNull();
  }

  @Test
  void fromRankingKeepsSearchMetadataWhenTheEnrichedCacheLacksIt() {
    Instant searchCreatedAt = Instant.parse("2020-01-01T00:00:00Z");
    Instant searchUpdatedAt = Instant.parse("2021-01-01T00:00:00Z");
    Instant searchPushedAt = Instant.parse("2022-01-01T00:00:00Z");
    RankedRepository item =
        new RankedRepository(
            "9",
            "acme/demo",
            2,
            3,
            1,
            "acme",
            "Kotlin",
            "from search",
            "https://github.com/acme/demo",
            searchCreatedAt,
            searchUpdatedAt,
            searchPushedAt,
            true);
    Repository sparse =
        new Repository(
            13L,
            9L,
            3L,
            "demo",
            "acme/demo",
            null,
            "PUBLIC",
            "main",
            null,
            false,
            false,
            21,
            2,
            4,
            1,
            7,
            false,
            null,
            null,
            null,
            null,
            null,
            now,
            now,
            now);
    when(activityClassifier.classify(any())).thenReturn(ActivityStatus.ACTIVE);
    when(catalog.findByGithubId(9L)).thenReturn(Optional.of(sparse));
    when(activityClassifier.classify(eq(false), eq(searchPushedAt)))
        .thenReturn(ActivityStatus.LOW_ACTIVITY);

    SearchResult result = enricher.fromRanking(4L, 2, item);

    assertThat(result.language()).isEqualTo("Kotlin");
    assertThat(result.description()).isEqualTo("from search");
    assertThat(result.repositoryCreatedAt()).isEqualTo(searchCreatedAt);
    assertThat(result.repositoryUpdatedAt()).isEqualTo(searchUpdatedAt);
    assertThat(result.activityAt()).isEqualTo(searchPushedAt);
    assertThat(result.activityStatus()).isEqualTo(ActivityStatus.LOW_ACTIVITY);
  }

  private RankedRepository item() {
    return new RankedRepository(
        "9",
        "acme/demo",
        2,
        3,
        1,
        "acme",
        "Java",
        "desc",
        "https://github.com/acme/demo",
        now,
        now,
        now,
        true);
  }

  private Repository repository(Instant enrichedAt) {
    return new Repository(
        13L,
        9L,
        3L,
        "demo",
        "acme/demo",
        "cached",
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        21,
        2,
        4,
        1,
        7,
        false,
        now.minus(Duration.ofDays(10)),
        now.minus(Duration.ofDays(1)),
        now.minus(Duration.ofHours(2)),
        null,
        null,
        enrichedAt,
        enrichedAt,
        enrichedAt);
  }
}
