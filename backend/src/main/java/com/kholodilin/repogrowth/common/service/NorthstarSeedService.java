package com.kholodilin.repogrowth.common.service;

import com.kholodilin.repogrowth.common.model.northstar.NorthstarCatalogEntry;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarContributorDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarFixtureGenerator;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarGrowthEvent;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarPathSnapshot;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarRankDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarReferrerSnapshot;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarRepoSpec;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarSearchQuerySpec;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarStatsDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarTopicWatchSpec;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarTrafficDay;
import com.kholodilin.repogrowth.common.repository.NorthstarSeedRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates northstar mock seeding: owners → stream repos → publish/track → metrics / referrers
 * / paths / search / topics / events. Accepts the full catalog or small subsets for unit tests.
 */
@Service
public class NorthstarSeedService {

  private static final Logger log = LoggerFactory.getLogger(NorthstarSeedService.class);

  private final NorthstarSeedRepository repository;
  private final NorthstarFixtureGenerator generator;
  private final Clock clock;

  public NorthstarSeedService(
      NorthstarSeedRepository repository, NorthstarFixtureGenerator generator, Clock clock) {
    this.repository = repository;
    this.generator = generator;
    this.clock = clock;
  }

  /** Full demo volume (71 repos × {@link NorthstarFixtureGenerator#TRAFFIC_DAYS}). */
  @Transactional
  public void seedFullFixture() {
    seedCatalog(generator.fullCatalog(), NorthstarFixtureGenerator.TRAFFIC_DAYS);
  }

  /**
   * Seeds the given catalog entries with the requested traffic-day window. Used by unit tests with
   * 1–2 repos and a short day override; production calls {@link #seedFullFixture()}.
   */
  @Transactional
  public void seedCatalog(List<NorthstarCatalogEntry> catalog, int trafficDays) {
    Instant now = clock.instant();
    LocalDate today = LocalDate.now(clock);
    Map<Long, Long> ownerIdsByGithubId = new HashMap<>();
    int northstarRepos = 0;
    int longLoginRepos = 0;
    int orbitRepos = 0;
    int quasarRepos = 0;
    int directoryRepos = 0;
    for (NorthstarCatalogEntry entry : catalog) {
      long ownerId =
          ownerIdsByGithubId.computeIfAbsent(
              entry.ownerGithubId(),
              githubId -> repository.upsertOwner(githubId, entry.ownerLogin()));
      seedRichRepository(ownerId, entry.spec(), entry.ordinal(), today, now, trafficDays);
      if (NorthstarFixtureGenerator.OWNER_LOGIN.equals(entry.ownerLogin())) {
        northstarRepos++;
      } else if (NorthstarFixtureGenerator.LONG_LOGIN_OWNER.equals(entry.ownerLogin())) {
        longLoginRepos++;
      } else if (NorthstarFixtureGenerator.ORBIT_OWNER_LOGIN.equals(entry.ownerLogin())) {
        orbitRepos++;
      } else if (NorthstarFixtureGenerator.QUASAR_OWNER_LOGIN.equals(entry.ownerLogin())) {
        quasarRepos++;
      } else {
        directoryRepos++;
      }
    }
    log.info(
        "Seeded northstar mock fixture: owner={} repos={} longLoginOwner={} longLoginRepos={} orbitRepos={} quasarRepos={} trafficDays={} directoryOwners={} directoryRepos={} (full metrics)",
        NorthstarFixtureGenerator.OWNER_LOGIN,
        northstarRepos,
        NorthstarFixtureGenerator.LONG_LOGIN_OWNER,
        longLoginRepos,
        orbitRepos,
        quasarRepos,
        trafficDays,
        NorthstarFixtureGenerator.DIRECTORY_OWNER_COUNT,
        directoryRepos);
  }

  /** Seeds a single catalog entry (test seam for 1-repo orchestration). */
  @Transactional
  public void seedEntry(NorthstarCatalogEntry entry, int trafficDays) {
    seedCatalog(List.of(entry), trafficDays);
  }

  private void seedRichRepository(
      long ownerId,
      NorthstarRepoSpec spec,
      int ordinal,
      LocalDate today,
      Instant now,
      int trafficDays) {
    long repositoryId = repository.upsertRepository(ownerId, spec, now);
    repository.publishAndTrack(repositoryId, !spec.privateRepo(), now);
    seedDailyMetrics(repositoryId, spec, ordinal, today, trafficDays);
    seedReferrersAndPaths(repositoryId, spec, ordinal, today, trafficDays);
    seedSearchHistory(repositoryId, spec, ordinal, today, trafficDays);
    seedTopicHistory(repositoryId, spec, ordinal, today, trafficDays);
    seedGrowthEvents(repositoryId, spec, ordinal, today);
  }

  private void seedDailyMetrics(
      long repositoryId, NorthstarRepoSpec spec, int ordinal, LocalDate today, int trafficDays) {
    for (NorthstarTrafficDay day : generator.trafficDays(ordinal, today, trafficDays)) {
      repository.upsertTrafficDay(repositoryId, day);
    }
    for (NorthstarStatsDay day : generator.statsDays(spec, today, trafficDays)) {
      repository.upsertStatsDay(repositoryId, day);
    }
    for (NorthstarContributorDay day : generator.contributorDays(spec, today, trafficDays)) {
      repository.replaceContributorDay(repositoryId, day);
    }
  }

  private void seedReferrersAndPaths(
      long repositoryId, NorthstarRepoSpec spec, int ordinal, LocalDate today, int trafficDays) {
    for (NorthstarReferrerSnapshot snapshot :
        generator.referrerSnapshots(ordinal, today, trafficDays)) {
      repository.upsertReferrerSnapshot(repositoryId, snapshot);
    }
    for (NorthstarPathSnapshot snapshot :
        generator.pathSnapshots(spec, ordinal, today, trafficDays)) {
      repository.upsertPathSnapshot(repositoryId, snapshot);
    }
  }

  private void seedSearchHistory(
      long repositoryId, NorthstarRepoSpec spec, int ordinal, LocalDate today, int trafficDays) {
    for (NorthstarSearchQuerySpec query : generator.searchQueries(spec)) {
      long queryId = repository.upsertSearchQuery(repositoryId, query.name(), query.query());
      seedRankSeries(
          repositoryId, queryId, false, ordinal, today, trafficDays, query.seriesOffset());
    }
  }

  private void seedTopicHistory(
      long repositoryId, NorthstarRepoSpec spec, int ordinal, LocalDate today, int trafficDays) {
    repository.replaceRepositoryTopics(repositoryId, spec.topics());
    for (NorthstarTopicWatchSpec watch : generator.topicWatches(spec)) {
      long watchId = repository.upsertTopicWatch(repositoryId, watch.topic(), watch.language());
      seedRankSeries(
          repositoryId, watchId, true, ordinal, today, trafficDays, watch.seriesOffset());
    }
  }

  private void seedRankSeries(
      long repositoryId,
      long definitionId,
      boolean topics,
      int ordinal,
      LocalDate today,
      int trafficDays,
      int seriesOffset) {
    for (NorthstarRankDay day : generator.rankDays(ordinal, today, trafficDays, seriesOffset)) {
      repository.upsertRankDay(repositoryId, definitionId, topics, day);
    }
  }

  private void seedGrowthEvents(
      long repositoryId, NorthstarRepoSpec spec, int ordinal, LocalDate today) {
    for (NorthstarGrowthEvent event : generator.growthEvents(spec, ordinal, today)) {
      repository.insertGrowthEvent(repositoryId, event);
    }
  }
}
