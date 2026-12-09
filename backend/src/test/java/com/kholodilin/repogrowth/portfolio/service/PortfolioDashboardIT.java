package com.kholodilin.repogrowth.portfolio.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.repository.GitHubOwnerJdbcRepository;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import com.kholodilin.repogrowth.collection.model.CollectionJobType;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.repository.CollectionJobJdbcRepository;
import com.kholodilin.repogrowth.collection.repository.CollectionRunJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.events.repository.GrowthEventJdbcRepository;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.DashboardState;
import com.kholodilin.repogrowth.search.repository.SearchQueryJdbcRepository;
import com.kholodilin.repogrowth.search.repository.SearchRunJdbcRepository;
import com.kholodilin.repogrowth.stats.repository.StatsJdbcRepository;
import com.kholodilin.repogrowth.stats.service.AdminStatsHistoryService;
import com.kholodilin.repogrowth.stats.service.StatsReadService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import com.kholodilin.repogrowth.traffic.model.PathRow;
import com.kholodilin.repogrowth.traffic.model.ReferrerRow;
import com.kholodilin.repogrowth.traffic.repository.TrafficJdbcRepository;
import com.kholodilin.repogrowth.traffic.service.AdminTrafficService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

class PortfolioDashboardIT extends AbstractPostgresTest {

  @Autowired PortfolioDashboardService analyticsService;
  @Autowired PublicationService publicationService;
  @Autowired AdminTrafficService adminTrafficService;
  @Autowired AdminStatsHistoryService adminStatsHistoryService;
  @Autowired StatsReadService statsReadService;
  @Autowired GitHubOwnerJdbcRepository ownerJdbcRepository;
  @Autowired RepositoryJdbcRepository repositoryJdbcRepository;
  @Autowired TrafficJdbcRepository trafficJdbcRepository;
  @Autowired StatsJdbcRepository statsJdbcRepository;
  @Autowired CollectionRunJdbcRepository runRepository;
  @Autowired CollectionJobJdbcRepository jobRepository;
  @Autowired JdbcClient jdbcClient;
  @Autowired Clock clock;
  @Autowired SearchQueryJdbcRepository searchQueryJdbcRepository;
  @Autowired SearchRunJdbcRepository searchRunJdbcRepository;
  @Autowired GrowthEventJdbcRepository growthEventJdbcRepository;

  private Repository kafka;
  private Repository outbox;

  @BeforeEach
  void seed() {
    wipeRepositoryData(jdbcClient);
  }

  @Test
  void noTrackedRepositoriesReturnsEmptyState() {
    DashboardResponse dashboard = dashboard("30d");
    assertThat(dashboard.state()).isEqualTo(DashboardState.NO_REPOSITORIES);
    assertThat(dashboard.summary().repositories()).isZero();
    assertThat(dashboard.traffic()).isEmpty();
    assertThat(dashboard.stats().points()).isEmpty();
    assertThat(dashboard.stats().totals().stars().value()).isNull();
    assertThat(dashboard.repositories()).isEmpty();
    assertThat(dashboard.highlights()).isEqualTo(DashboardResponse.Highlights.none());
  }

  @Test
  void trackedRepositoriesWithoutTrafficReturnFirstCollectionState() {
    createRepos();
    DashboardResponse dashboard = dashboard("30d");
    assertThat(dashboard.state()).isEqualTo(DashboardState.FIRST_COLLECTION);
    assertThat(dashboard.summary().repositories()).isEqualTo(2);
    assertThat(dashboard.summary().views().value()).isNull();
    assertThat(dashboard.traffic()).isEmpty();
    assertThat(dashboard.stats().points()).isEmpty();
    assertThat(dashboard.stats().totals().stars().value()).isNull();
    assertThat(dashboard.repositories()).hasSize(2);
    assertThat(dashboard.repositories())
        .extracting(DashboardResponse.RepositoryRow::fullName)
        .containsExactlyInAnyOrder("acme/kafka-starter", "acme/spring-outbox");
    assertThat(dashboard.repositories()).allMatch(row -> row.forks() == 2);
  }

  @Test
  void dashboardComputesGrowthGapsAndPartialCollection() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(8), 100, 50, 10, 8);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(6), 120, 60, 12, 9);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(4), 80, 40, 8, 6);
    trafficJdbcRepository.upsertDaily(outbox.id(), today.minusDays(8), 40, 20, 4, 3);
    trafficJdbcRepository.upsertDaily(outbox.id(), today.minusDays(6), 50, 25, 5, 4);
    trafficJdbcRepository.upsertDaily(outbox.id(), today.minusDays(4), 30, 15, 3, 2);

    statsJdbcRepository.upsertDailyStats(kafka.id(), today.minusDays(10), 35, 8, 2, 0, 0);
    statsJdbcRepository.upsertDailyStats(outbox.id(), today.minusDays(10), 120, 20, 4, 1, 0);
    repositoryJdbcRepository.upsertHealth(
        kafka.id(),
        new com.kholodilin.repogrowth.catalog.model.RepositoryHealthFacts(
            "https://example.com", true, true, true, true, true, true, true, true, true, true));

    CollectionRun kafkaRun = runRepository.insertIgnore(kafka.id(), today, 4);
    jobRepository.insertIgnore(kafkaRun.id(), kafka.id(), today, CollectionJobType.TRAFFIC);
    jobRepository.insertIgnore(kafkaRun.id(), kafka.id(), today, CollectionJobType.REFERRERS);
    jobRepository.insertIgnore(kafkaRun.id(), kafka.id(), today, CollectionJobType.POPULAR_PATHS);
    jobRepository.insertIgnore(
        kafkaRun.id(), kafka.id(), today, CollectionJobType.REPOSITORY_STATS);
    jobRepository
        .findByRun(kafkaRun.id())
        .forEach(job -> {
          if (job.jobType() == CollectionJobType.POPULAR_PATHS) {
            jobRepository.markFailed(job.id(), "GITHUB_ERROR", "boom");
          } else {
            jobRepository.markSuccess(job.id());
          }
        });
    runRepository.refreshAggregates(kafkaRun.id());

    CollectionRun outboxRun = runRepository.insertIgnore(outbox.id(), today, 4);
    for (CollectionJobType type : CollectionJobType.values()) {
      jobRepository.insertIgnore(outboxRun.id(), outbox.id(), today, type);
    }
    jobRepository.findByRun(outboxRun.id()).forEach(job -> jobRepository.markSuccess(job.id()));
    runRepository.refreshAggregates(outboxRun.id());

    DashboardResponse dashboard = dashboard("7d");
    assertThat(dashboard.state()).isEqualTo(DashboardState.READY);
    assertThat(dashboard.period()).isEqualTo("7d");
    assertThat(dashboard.summary().repositories()).isEqualTo(2);
    assertThat(dashboard.summary().visitors().value()).isEqualTo(140);
    assertThat(dashboard.summary().visitors().growthPercent()).isNull();
    assertThat(dashboard.summary().visitors().coverage().complete()).isFalse();
    assertThat(dashboard.summary().views().value()).isEqualTo(280);
    assertThat(dashboard.summary().uniqueCloners().value()).isEqualTo(21);
    assertThat(dashboard.summary().stars().total()).isEqualTo(169);
    assertThat(dashboard.summary().stars().change()).isEqualTo(14);
    assertThat(dashboard.stats().totals().stars().value()).isEqualTo(155);
    assertThat(dashboard.stats().totals().stars().absoluteChange()).isNull();
    assertThat(dashboard.stats().points()).isEmpty();
    assertThat(dashboard.partialData()).isNull();
    assertThat(dashboard.collectionWarning()).isNotNull();
    assertThat(dashboard.collectionWarning().partialRepositories()).isEqualTo(1);

    assertThat(dashboard.traffic())
        .extracting(DashboardResponse.TrafficPoint::date)
        .containsExactly(today.minusDays(6), today.minusDays(5), today.minusDays(4));
    assertThat(dashboard.traffic().getFirst().clones()).isEqualTo(17);
    assertThat(dashboard.traffic().getFirst().uniqueCloners()).isEqualTo(13);
    assertThat(dashboard.traffic().get(1).clones()).isNull();
    assertThat(dashboard.traffic().get(1).uniqueCloners()).isNull();
    assertThat(dashboard.traffic().get(1).views()).isNull();
    assertThat(dashboard.traffic().get(1).missingRepositories()).isEqualTo(2);
    assertThat(dashboard.traffic().get(0).missingRepositories()).isZero();
    DashboardResponse.TrafficPoint firstDay = dashboard.traffic().getFirst();
    assertThat(firstDay.views()).isEqualTo(170);
    assertThat(firstDay.visitors()).isEqualTo(85);
    assertThat(firstDay.clones()).isEqualTo(17);
    assertThat(firstDay.viewsLeaders())
        .containsExactly(
            new DashboardResponse.TrafficLeader("acme/kafka-starter", 120),
            new DashboardResponse.TrafficLeader("acme/spring-outbox", 50));
    assertThat(firstDay.visitorsLeaders())
        .containsExactly(
            new DashboardResponse.TrafficLeader("acme/kafka-starter", 60),
            new DashboardResponse.TrafficLeader("acme/spring-outbox", 25));
    assertThat(firstDay.clonesLeaders())
        .containsExactly(
            new DashboardResponse.TrafficLeader("acme/kafka-starter", 12),
            new DashboardResponse.TrafficLeader("acme/spring-outbox", 5));
    assertThat(dashboard.traffic()).noneMatch(point -> point.date().equals(today));

    DashboardResponse.RepositoryRow kafkaRow =
        dashboard.repositories().stream()
            .filter(row -> row.fullName().equals("acme/kafka-starter"))
            .findFirst()
            .orElseThrow();
    assertThat(kafkaRow.visitors()).isEqualTo(100);
    assertThat(kafkaRow.growthPercent()).isNull();
    assertThat(kafkaRow.forks()).isEqualTo(2);
    assertThat(kafkaRow.discoverabilityPassed()).isEqualTo(8);
    assertThat(kafkaRow.discoverabilityTotal()).isEqualTo(13);
    assertThat(kafkaRow.trafficNotice()).isNotNull();
    assertThat(kafkaRow.trafficNotice().reason()).isEqualTo("GITHUB_DATA_MISSING");
    assertThat(kafkaRow.trafficNotice().date()).isEqualTo(today.minusDays(1));
    assertThat(kafkaRow.trafficNotice().lastTrafficDate()).isEqualTo(today.minusDays(4));
    assertThat(dashboard.highlights().visitors()).isNull();
    assertThat(dashboard.highlights().rankRise()).isNull();
    assertThat(dashboard.highlights().events()).isNull();
    assertThat(kafkaRow.collectionStatus()).isEqualTo("PARTIAL");
    assertThat(
            dashboard.repositories().stream()
                .filter(row -> row.fullName().equals("acme/spring-outbox"))
                .findFirst()
                .orElseThrow()
                .discoverabilityPassed())
        .isNull();
    assertThat(
            dashboard.repositories().stream()
                .filter(row -> row.fullName().equals("acme/spring-outbox"))
                .findFirst()
                .orElseThrow()
                .discoverabilityTotal())
        .isNull();
    assertThat(kafkaRow.jobs())
        .extracting(DashboardResponse.JobStatus::jobType)
        .contains("TRAFFIC", "POPULAR_PATHS");

    DashboardResponse all = dashboard("all");
    assertThat(all.summary().views().growthPercent()).isNull();
    assertThat(all.summary().stars().change()).isNull();
  }

  @Test
  void trafficCardsShowTheLatestSnapshotForEveryPeriod() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    Instant before = today.minusDays(3).atTime(12, 0).atZone(clock.getZone()).toInstant();
    Instant latest = today.atTime(12, 0).atZone(clock.getZone()).toInstant();

    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(4), 37, 2, 0, 0);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(1), 6, 1, 0, 0);

    LocalDate beforeDate = today.minusDays(3);
    trafficJdbcRepository.insertReferrers(kafka.id(), beforeDate, before, "github.com", 40, 2);
    trafficJdbcRepository.insertReferrers(kafka.id(), today, latest, "github.com", 81, 3);
    trafficJdbcRepository.insertReferrers(kafka.id(), today, latest, "mvnrepository.com", 1, 1);
    trafficJdbcRepository.insertPath(
        kafka.id(), beforeDate, before, "/readme", "README", 20, 2, false);
    trafficJdbcRepository.insertPath(kafka.id(), today, latest, "/readme", "README", 38, 5, false);
    trafficJdbcRepository.insertPath(kafka.id(), today, latest, "/pulse", "Pulse", 17, 1, true);

    AdminTrafficService.RepositoryTrafficSnapshot sevenDays =
        adminTrafficService.traffic(kafka.id(), "7d", false);
    assertThat(sevenDays.referrers())
        .containsExactly(
            new ReferrerRow("github.com", 81, 3), new ReferrerRow("mvnrepository.com", 1, 1));
    assertThat(sevenDays.paths()).containsExactly(new PathRow("/readme", "README", 38, 5, false));
    assertThat(adminTrafficService.traffic(kafka.id(), "7d", true).paths())
        .containsExactly(
            new PathRow("/readme", "README", 38, 5, false),
            new PathRow("/pulse", "Pulse", 17, 1, true));
    assertThat(sevenDays.referrerSnapshotAt()).isEqualTo(latest);
    assertThat(sevenDays.pathSnapshotAt()).isEqualTo(latest);

    AdminTrafficService.RepositoryTrafficSnapshot oneDay =
        adminTrafficService.traffic(kafka.id(), "1d", false);
    assertThat(oneDay.referrers()).isEqualTo(sevenDays.referrers());
    assertThat(oneDay.paths()).isEqualTo(sevenDays.paths());
  }

  @Test
  void trafficTotalsCompareWithThePreviousPeriod() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(20), 100, 50, 20, 10);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(8), 20, 10, 4, 2);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(1), 40, 5, 8, 1);
    trafficJdbcRepository.upsertDaily(kafka.id(), today, 7, 1, 1, 1);

    AdminTrafficService.RepositoryTrafficSnapshot week =
        adminTrafficService.traffic(kafka.id(), "7d", false);
    assertThat(week.totals().views().value()).isEqualTo(40);
    assertThat(week.totals().views().growthPercent()).isNull();
    assertThat(week.totals().uniqueVisitors().value()).isEqualTo(5);
    assertThat(week.totals().uniqueVisitors().growthPercent()).isNull();
    assertThat(week.totals().clones().value()).isEqualTo(8);
    assertThat(week.totals().clones().growthPercent()).isNull();
    assertThat(week.totals().uniqueCloners().value()).isEqualTo(1);
    assertThat(week.totals().uniqueCloners().growthPercent()).isNull();

    AdminTrafficService.RepositoryTrafficSnapshot oneDay =
        adminTrafficService.traffic(kafka.id(), "1d", false);
    assertThat(oneDay.totals().views().value()).isEqualTo(40);
    assertThat(oneDay.totals().views().growthPercent()).isNull();

    AdminTrafficService.RepositoryTrafficSnapshot all =
        adminTrafficService.traffic(kafka.id(), "all", false);
    assertThat(all.totals().views().value()).isEqualTo(160);
    assertThat(all.totals().views().growthPercent()).isNull();
  }

  @Test
  void trafficHistoryReturnsSnapshotValuesWithSignedDeltas() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    Instant before = today.minusDays(3).atTime(12, 0).atZone(clock.getZone()).toInstant();
    Instant current = today.minusDays(1).atTime(12, 0).atZone(clock.getZone()).toInstant();
    LocalDate beforeDate = today.minusDays(3);
    LocalDate currentDate = today.minusDays(1);
    trafficJdbcRepository.insertReferrers(kafka.id(), beforeDate, before, "github.com", 215, 4);
    trafficJdbcRepository.insertReferrers(kafka.id(), currentDate, current, "github.com", 230, 6);
    trafficJdbcRepository.insertReferrers(kafka.id(), currentDate, current, "doubao.com", 1, 1);
    trafficJdbcRepository.insertPath(
        kafka.id(), beforeDate, before, "/readme", "README", 38, 5, false);
    trafficJdbcRepository.insertPath(
        kafka.id(), currentDate, current, "/readme", "README", 50, 8, false);
    trafficJdbcRepository.insertPath(
        kafka.id(), currentDate, current, "/pulse", "Pulse", 17, 1, false);

    AdminTrafficService.SnapshotHistoryResponse referrers =
        adminTrafficService.snapshotHistory(kafka.id(), "referrers", 2, false);
    assertThat(referrers.kind()).isEqualTo("REFERRERS");
    assertThat(referrers.from()).isEqualTo(today.minusDays(1));
    assertThat(referrers.dates()).containsExactly(today.minusDays(1));
    assertThat(referrers.rows())
        .containsExactly(
            new AdminTrafficService.SnapshotHistoryRow(
                "github.com",
                null,
                List.of(
                    new AdminTrafficService.SnapshotHistoryCell(
                        today.minusDays(1), 6, 230, 2, 15, false))),
            new AdminTrafficService.SnapshotHistoryRow(
                "doubao.com",
                null,
                List.of(
                    new AdminTrafficService.SnapshotHistoryCell(
                        today.minusDays(1), 1, 1, null, null, true))));

    AdminTrafficService.SnapshotHistoryResponse paths =
        adminTrafficService.snapshotHistory(kafka.id(), "paths", 14, false);
    assertThat(paths.dates()).containsExactly(today.minusDays(3), today.minusDays(1));
    assertThat(paths.rows())
        .containsExactly(
            new AdminTrafficService.SnapshotHistoryRow(
                "/readme",
                "README",
                List.of(
                    new AdminTrafficService.SnapshotHistoryCell(
                        today.minusDays(3), 5, 38, null, null, false),
                    new AdminTrafficService.SnapshotHistoryCell(
                        today.minusDays(1), 8, 50, 3, 12, false))),
            new AdminTrafficService.SnapshotHistoryRow(
                "/pulse",
                "Pulse",
                List.of(
                    new AdminTrafficService.SnapshotHistoryCell(
                        today.minusDays(3), null, null, null, null, false),
                    new AdminTrafficService.SnapshotHistoryCell(
                        today.minusDays(1), 1, 17, null, null, true))));
  }

  @Test
  void snapshotPeriodsReadTheArchiveAndUseSharedCalendarBoundaries() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    for (int age : List.of(400, 35, 20, 1, 0)) {
      LocalDate day = today.minusDays(age);
      Instant collected = day.atTime(12, 0).toInstant(ZoneOffset.UTC);
      trafficJdbcRepository.insertReferrers(kafka.id(), day, collected, "github.com", age, age);
      trafficJdbcRepository.insertPath(
          kafka.id(), day, collected, "/readme", "README", age, age, false);
    }
    LocalDate restricted = today.minusDays(500);
    trafficJdbcRepository.insertPath(
        kafka.id(),
        restricted,
        restricted.atStartOfDay().toInstant(ZoneOffset.UTC),
        "/settings",
        "Settings",
        3,
        3,
        true);
    for (String kind : List.of("referrers", "paths")) {
      var one = adminTrafficService.snapshotHistory(kafka.id(), kind, "1d", null, false);
      assertThat(one.from()).isEqualTo(today.minusDays(1));
      assertThat(one.to()).isEqualTo(today.minusDays(1));
      assertThat(one.days()).isEqualTo(1);
      assertThat(one.dates()).containsExactly(today.minusDays(1));
      var month = adminTrafficService.snapshotHistory(kafka.id(), kind, "30d", 1, false);
      assertThat(month.from()).isEqualTo(today.minusDays(29));
      assertThat(month.dates()).containsExactly(today.minusDays(20), today.minusDays(1), today);
      assertThat(month.rows().getFirst().cells().getFirst().viewsDelta()).isEqualTo(-15);
      assertThat(adminTrafficService.snapshotHistory(kafka.id(), kind, "7d", null, false).days())
          .isEqualTo(7);
      assertThat(adminTrafficService.snapshotHistory(kafka.id(), kind, "90d", null, false).dates())
          .contains(today.minusDays(35));
      assertThat(adminTrafficService.snapshotHistory(kafka.id(), kind, "1y", null, false).dates())
          .doesNotContain(today.minusDays(400));
      assertThat(adminTrafficService.snapshotHistory(kafka.id(), kind, "all", null, false).from())
          .isEqualTo(today.minusDays(400));
    }
    assertThat(adminTrafficService.snapshotHistory(kafka.id(), "paths", "all", null, true).from())
        .isEqualTo(restricted);
    assertThat(
            adminTrafficService.snapshotHistory(outbox.id(), "paths", "all", null, false).dates())
        .isEmpty();
    assertThat(
            adminTrafficService
                .snapshotHistory(outbox.id(), "referrers", "all", null, false)
                .from())
        .isEqualTo(today);
    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            adminTrafficService.snapshotHistory(kafka.id(), "referrers", "invalid", null, false))
        .isInstanceOf(com.kholodilin.repogrowth.common.api.ApiException.class)
        .hasMessageContaining("Unsupported period");
  }

  @Test
  void trafficHistoryClampsTheRequestedWindowToTwoWeeks() {
    createRepos();
    LocalDate today = LocalDate.now(clock);

    AdminTrafficService.SnapshotHistoryResponse wide =
        adminTrafficService.snapshotHistory(kafka.id(), null, 90, false);

    assertThat(wide.kind()).isEqualTo("REFERRERS");
    assertThat(wide.days()).isEqualTo(14);
    assertThat(wide.from()).isEqualTo(today.minusDays(13));
  }

  @Test
  void statsHistoryReturnsCollectedDaysInTheRequestedPeriod() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    statsJdbcRepository.upsertDailyStats(kafka.id(), today.minusDays(10), 35, 8, 2, 0, 4);
    statsJdbcRepository.upsertDailyStats(kafka.id(), today.minusDays(3), 40, 9, 3, 0, 5);
    statsJdbcRepository.upsertDailyStats(kafka.id(), today, 41, 10, 3, 0, 6);

    AdminStatsHistoryService.RepositoryStatsHistory week =
        adminStatsHistoryService.statsHistory(kafka.id(), "7d");
    assertThat(week.period()).isEqualTo("7d");
    assertThat(week.points())
        .containsExactly(
            new AdminStatsHistoryService.StatsHistoryPoint(today.minusDays(3), 40, 3, 9, 5),
            new AdminStatsHistoryService.StatsHistoryPoint(today, 41, 3, 10, 6));
    assertThat(week.totals().stars())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(41, 1, 2.5));
    assertThat(week.totals().forks())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(3, 0, 0.0));
    assertThat(week.totals().watchers())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(10, 1, 11.1));
    assertThat(week.totals().contributors())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(6, 1, 20.0));

    AdminStatsHistoryService.RepositoryStatsHistory all =
        adminStatsHistoryService.statsHistory(kafka.id(), "all");
    assertThat(all.points())
        .extracting(AdminStatsHistoryService.StatsHistoryPoint::date)
        .containsExactly(today.minusDays(10), today.minusDays(3), today);
    assertThat(all.points().getFirst().contributors()).isEqualTo(4);
    assertThat(all.totals().stars())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(41, null, null));
    assertThat(all.totals().forks().value()).isEqualTo(3);
    assertThat(all.totals().watchers().absoluteChange()).isNull();
    assertThat(all.totals().contributors().growthPercent()).isNull();
  }

  @Test
  void statsHistoryKeepsTheLatestLevelWhenTheWindowHasNoChange() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    AdminStatsHistoryService.RepositoryStatsHistory empty =
        adminStatsHistoryService.statsHistory(kafka.id(), "30d");
    assertThat(empty.points()).isEmpty();
    assertThat(empty.totals().stars().value()).isNull();
    assertThat(empty.totals().stars().absoluteChange()).isNull();

    statsJdbcRepository.upsertDailyStats(kafka.id(), today.minusDays(10), 35, 8, 2, 0, 4);

    AdminStatsHistoryService.RepositoryStatsHistory day =
        adminStatsHistoryService.statsHistory(kafka.id(), "1d");
    assertThat(day.points()).isEmpty();
    assertThat(day.totals().stars())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(35, null, null));
    assertThat(day.totals().forks().value()).isEqualTo(2);
    assertThat(day.totals().watchers().value()).isEqualTo(8);
    assertThat(day.totals().contributors().value()).isEqualTo(4);

    AdminStatsHistoryService.RepositoryStatsHistory month =
        adminStatsHistoryService.statsHistory(kafka.id(), "30d");
    assertThat(month.points())
        .containsExactly(
            new AdminStatsHistoryService.StatsHistoryPoint(today.minusDays(10), 35, 2, 8, 4));
    assertThat(month.totals().stars())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(35, null, null));
    assertThat(adminStatsHistoryService.statsHistory(kafka.id(), "all").totals().stars().value())
        .isEqualTo(35);
  }

  @Test
  void statsHistoryUsesTheLevelChangeInsideTheWindow() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    statsJdbcRepository.upsertDailyStats(kafka.id(), today.minusDays(1), 0, 0, 22, 0, 8);
    statsJdbcRepository.upsertDailyStats(kafka.id(), today, 6, 0, 19, 0, 10);

    AdminStatsHistoryService.RepositoryStatsHistory month =
        adminStatsHistoryService.statsHistory(kafka.id(), "30d");
    assertThat(month.totals().stars())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(6, 6, null));
    assertThat(month.totals().forks())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(19, -3, -13.6));
    assertThat(month.totals().watchers())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(0, 0, 0.0));
    assertThat(month.totals().contributors())
        .isEqualTo(new AdminStatsHistoryService.StatsMetricTotal(10, 2, 25.0));

    AdminStatsHistoryService.RepositoryStatsHistory week =
        adminStatsHistoryService.statsHistory(kafka.id(), "7d");
    assertThat(week.totals().stars().value()).isEqualTo(month.totals().stars().value());
    assertThat(week.totals().forks()).isEqualTo(month.totals().forks());

    // 1d ends yesterday — do not show today's unfinished tip on the KPI card.
    AdminStatsHistoryService.RepositoryStatsHistory day =
        adminStatsHistoryService.statsHistory(kafka.id(), "1d");
    assertThat(day.totals().stars().value()).isEqualTo(0);
    assertThat(day.totals().forks().value()).isEqualTo(22);
    assertThat(day.totals().watchers().value()).isEqualTo(0);
    assertThat(day.totals().contributors().value()).isEqualTo(8);
  }

  @Test
  void trafficHistoryRejectsAnUnknownKind() {
    createRepos();

    assertThatThrownBy(() -> adminTrafficService.snapshotHistory(kafka.id(), "sources", 7, false))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("sources");
    assertThat(adminTrafficService.snapshotHistory(kafka.id(), "paths", null, true).days())
        .isPositive();
    assertThat(analyticsService.portfolio("7d", true).repositories()).isEqualTo(2);
    assertThat(analyticsService.portfolio("all", true).stars()).isEqualTo(169);
    assertThat(analyticsService.portfolio("1d", true).repositories()).isEqualTo(2);
    assertThat(analyticsService.portfolio("90d", true).repositories()).isEqualTo(2);
    assertThat(analyticsService.portfolio("1y", true).repositories()).isEqualTo(2);
    assertThat(analyticsService.portfolio("nope", true).repositories()).isEqualTo(2);
    assertThat(adminTrafficService.traffic(kafka.id(), "all", true).repository().id())
        .isEqualTo(kafka.id());
  }

  @Test
  void portfolioHighlightsFollowTheSelectedPeriod() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    // A valid comparison needs real observations, including genuine zero days.
    for (int daysAgo = 1; daysAgo <= 13; daysAgo++) {
      trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(daysAgo), 0, 0, 0, 0);
      trafficJdbcRepository.upsertDaily(outbox.id(), today.minusDays(daysAgo), 0, 0, 0, 0);
    }
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(3), 20, 80, 1, 1);
    trafficJdbcRepository.upsertDaily(outbox.id(), today.minusDays(3), 8, 10, 1, 1);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(10), 10, 40, 1, 1);
    trafficJdbcRepository.upsertDaily(outbox.id(), today.minusDays(10), 8, 10, 1, 1);

    long outboxQuery =
        searchQueryJdbcRepository.insert(kafka.id(), "outbox", "outbox", true, 50).id();
    long kafkaQuery =
        searchQueryJdbcRepository.insert(outbox.id(), "kafka", "kafka", true, 50).id();
    succeed(outboxQuery, kafka.id(), today.minusDays(10), 22);
    succeed(outboxQuery, kafka.id(), today.minusDays(2), 14);
    succeed(kafkaQuery, outbox.id(), today.minusDays(10), 4);
    succeed(kafkaQuery, outbox.id(), today.minusDays(2), 11);

    growthEventJdbcRepository.insertManual(
        kafka.id(),
        today.minusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant(),
        "PROMOTION",
        "LINKEDIN_POST",
        "Launch",
        null,
        null);
    growthEventJdbcRepository.insertManual(
        kafka.id(),
        today.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant(),
        "PROMOTION",
        "REDDIT_POST",
        "Thread",
        null,
        null);
    growthEventJdbcRepository.insertManual(
        outbox.id(),
        today.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant(),
        "PROMOTION",
        "CUSTOM",
        "Note",
        null,
        null);
    growthEventJdbcRepository.insertManual(
        kafka.id(),
        today.minusDays(40).atStartOfDay(ZoneOffset.UTC).toInstant(),
        "PROMOTION",
        "HABR_ARTICLE",
        "Old",
        null,
        null);

    DashboardResponse dashboard = dashboard("7d");
    assertThat(dashboard.highlights().rankRise().queryName()).isEqualTo("outbox");
    assertThat(dashboard.highlights().rankRise().fromRank()).isEqualTo(22);
    assertThat(dashboard.highlights().rankRise().toRank()).isEqualTo(14);
    assertThat(dashboard.highlights().rankRise().repositoryId()).isEqualTo(kafka.id());
    assertThat(dashboard.highlights().rankDrop().queryName()).isEqualTo("kafka");
    assertThat(dashboard.highlights().rankDrop().fromRank()).isEqualTo(4);
    assertThat(dashboard.highlights().rankDrop().toRank()).isEqualTo(11);
    assertThat(dashboard.highlights().events().count()).isEqualTo(3);
    assertThat(dashboard.highlights().events().repositoryId()).isEqualTo(kafka.id());
    assertThat(dashboard.highlights().events().repositoryNames())
        .containsExactly("acme/kafka-starter", "acme/spring-outbox");
    assertThat(dashboard.highlights().visitors().fullName()).isEqualTo("acme/kafka-starter");
  }

  private void succeed(long queryId, long repositoryId, LocalDate date, int position) {
    searchRunJdbcRepository.insertIgnore(queryId, repositoryId, date);
    searchRunJdbcRepository.markSuccess(
        searchRunJdbcRepository.find(queryId, date).orElseThrow().id(), 50, position);
  }

  @Test
  void portfolioStatsSumsTrackedSnapshotsInsideTheWindow() {
    createRepos();
    LocalDate today = LocalDate.now(clock);
    trafficJdbcRepository.upsertDaily(kafka.id(), today.minusDays(1), 1, 1, 0, 0);
    trafficJdbcRepository.upsertDaily(outbox.id(), today.minusDays(1), 1, 1, 0, 0);
    statsJdbcRepository.upsertDailyStats(kafka.id(), today.minusDays(4), 100, 4, 2, 0, 0);
    statsJdbcRepository.upsertDailyStats(outbox.id(), today.minusDays(4), 50, 1, 1, 0, 0);
    statsJdbcRepository.upsertDailyStats(kafka.id(), today.minusDays(2), 106, 4, 2, 0, 4);
    statsJdbcRepository.upsertDailyStats(kafka.id(), today.minusDays(1), 110, 4, 2, 0, 4);
    statsJdbcRepository.upsertDailyStats(outbox.id(), today.minusDays(1), 50, 1, 1, 0, 0);
    statsJdbcRepository.replaceContributorLogins(
        kafka.id(), today.minusDays(1), java.util.List.of("alice", "bob"));
    statsJdbcRepository.replaceContributorLogins(
        outbox.id(), today.minusDays(1), java.util.List.of("bob"));

    DashboardResponse week = dashboard("7d");
    assertThat(week.stats().points())
        .extracting(DashboardResponse.StatsPoint::date)
        .containsExactly(
            today.minusDays(4), today.minusDays(3), today.minusDays(2), today.minusDays(1));
    assertThat(week.stats().points().get(1).stars()).isNull();
    assertThat(week.stats().points().get(2).stars()).isEqualTo(106);
    assertThat(week.stats().points().get(2).missingRepositories()).isEqualTo(1);
    assertThat(week.stats().points().get(2).starsLeaders())
        .extracting(DashboardResponse.TrafficLeader::fullName)
        .containsExactly("acme/kafka-starter");
    assertThat(week.stats().points().get(3).starsLeaders())
        .extracting(DashboardResponse.TrafficLeader::fullName)
        .containsExactly("acme/kafka-starter", "acme/spring-outbox");
    assertThat(week.stats().totals().stars())
        .isEqualTo(new DashboardResponse.StatsTotal(160, 10, 6.7));
    assertThat(week.stats().totals().forks())
        .isEqualTo(new DashboardResponse.StatsTotal(3, 0, 0.0));
    assertThat(week.stats().totals().watchers())
        .isEqualTo(new DashboardResponse.StatsTotal(5, 0, 0.0));
    assertThat(week.stats().totals().contributors())
        .isEqualTo(new DashboardResponse.StatsTotal(2, null, null, false));
    assertThat(week.stats().points().get(3).contributors()).isEqualTo(2);

    DashboardResponse day = dashboard("1d");
    assertThat(day.stats().points())
        .extracting(DashboardResponse.StatsPoint::date)
        .containsExactly(today.minusDays(1));
    assertThat(day.stats().totals().stars().value()).isEqualTo(160);
    assertThat(day.stats().totals().stars().absoluteChange()).isNull();

    DashboardResponse all = dashboard("all");
    assertThat(all.stats().totals().stars().value()).isEqualTo(160);
    assertThat(all.stats().totals().stars().absoluteChange()).isNull();
    assertThat(all.stats().totals().stars().growthPercent()).isNull();
  }

  private void createRepos() {
    GitHubOwner owner =
        ownerJdbcRepository.upsert(100L, "acme", OwnerType.USER, null, "https://github.com/acme");
    kafka = track(owner, 201L, "kafka-starter", "acme/kafka-starter", 41);
    outbox = track(owner, 202L, "spring-outbox", "acme/spring-outbox", 128);
  }

  private Repository track(
      GitHubOwner owner, long githubId, String name, String fullName, int stars) {
    Repository repository =
        repositoryJdbcRepository.upsertKeepingTracking(
            new Repository(
                null,
                githubId,
                owner.id(),
                name,
                fullName,
                name,
                "PUBLIC",
                "main",
                "Java",
                false,
                false,
                stars,
                0,
                2,
                0,
                0,
                false,
                Instant.parse("2024-01-01T00:00:00Z"),
                Instant.parse("2026-01-01T00:00:00Z"),
                null,
                null,
                null,
                null,
                null,
                null));
    repositoryJdbcRepository.markAccountAccessible(repository.id());
    repositoryJdbcRepository.setTracking(repository.id(), true);
    return repositoryJdbcRepository.findById(repository.id()).orElseThrow();
  }

  @Test
  void missingCurrentAndBaselineNeverBecomeZerosOrFalseDeclines() {
    createRepos();
    LocalDate yesterday = LocalDate.now(clock).minusDays(1);
    trafficJdbcRepository.upsertDaily(kafka.id(), yesterday.minusDays(1), 10, 4, 8, 2);
    var missing = adminTrafficService.traffic(kafka.id(), "1d", false);
    assertThat(missing.totals().views().value()).isNull();
    assertThat(missing.totals().views().growthPercent()).isNull();
    assertThat(missing.totals().views().coverage().observedDays()).isZero();
    trafficJdbcRepository.upsertDaily(kafka.id(), yesterday, 0, 0, 0, 0);
    var zero = adminTrafficService.traffic(kafka.id(), "1d", false);
    assertThat(zero.totals().views().value()).isZero();
    assertThat(zero.totals().views().growthPercent()).isEqualTo(-100.0);
    var portfolio = dashboard("1d");
    assertThat(portfolio.summary().views().coverage().observedDays()).isEqualTo(1);
    assertThat(portfolio.summary().views().coverage().expectedDays()).isEqualTo(2);
    assertThat(portfolio.summary().views().growthPercent()).isNull();
    var absentRow =
        portfolio.repositories().stream()
            .filter(row -> row.id() == outbox.id())
            .findFirst()
            .orElseThrow();
    assertThat(absentRow.views()).isNull();
    assertThat(absentRow.growthPercent()).isNull();
    assertThat(trafficJdbcRepository.observedDays(java.util.Set.of(), yesterday, yesterday))
        .isZero();
    assertThat(
            trafficJdbcRepository.observedDays(
                java.util.Set.of(kafka.id()), yesterday, yesterday.minusDays(1)))
        .isZero();
  }

  @Test
  void portfolioCoverageAndSeriesOnlyIncludeVisibleRepositories() {
    createRepos();
    LocalDate yesterday = LocalDate.now(clock).minusDays(1);
    trafficJdbcRepository.upsertDaily(kafka.id(), yesterday, 5, 2, 1, 1);
    trafficJdbcRepository.upsertDaily(outbox.id(), yesterday, 99, 99, 99, 99);
    jdbcClient
        .sql(
            """
            UPDATE repository
            SET visibility = 'PUBLIC',
                visibility_verified_at = :verified
            WHERE id = :id
            """)
        .param("id", kafka.id())
        .param("verified", java.sql.Timestamp.from(java.time.Instant.now(clock)))
        .update();
    publicationService.publish(
        kafka.id(), new PublicationService.Policy(true, true, true, true, true, true));
    jdbcClient
        .sql("UPDATE repository SET visibility = 'PRIVATE' WHERE id = :id")
        .param("id", outbox.id())
        .update();
    // Anonymous/public portfolio: private repos and unpublished publics stay hidden.
    var dashboard = analyticsService.dashboard("1d", null, false, Set.of()).response();
    assertThat(dashboard.summary().repositories()).isEqualTo(1);
    assertThat(dashboard.summary().views().value()).isEqualTo(5);
    assertThat(dashboard.summary().views().coverage().expectedDays()).isEqualTo(1);
    assertThat(dashboard.traffic()).hasSize(1);
    assertThat(dashboard.traffic().getFirst().views()).isEqualTo(5);
    assertThat(dashboard.traffic().getFirst().viewsLeaders())
        .extracting(DashboardResponse.TrafficLeader::fullName)
        .containsExactly(kafka.fullName());
  }

  @Test
  void publicPortfolioUsesCategorySpecificPublicationSets() {
    GitHubOwner owner =
        ownerJdbcRepository.upsert(100L, "acme", OwnerType.USER, null, "https://github.com/acme");
    kafka = track(owner, 201L, "a", "acme/a", 10);
    outbox = track(owner, 202L, "b", "acme/b", 20);
    Repository third = track(owner, 203L, "c", "acme/c", 40);
    LocalDate current = LocalDate.now(clock).minusDays(1);
    LocalDate previous = current.minusDays(1);

    trafficJdbcRepository.upsertDaily(kafka.id(), previous, 80, 8, 8, 4);
    trafficJdbcRepository.upsertDaily(outbox.id(), previous, 160, 16, 16, 8);
    trafficJdbcRepository.upsertDaily(third.id(), previous, 320, 32, 32, 16);
    trafficJdbcRepository.upsertDaily(kafka.id(), current, 100, 10, 10, 5);
    trafficJdbcRepository.upsertDaily(outbox.id(), current, 200, 20, 20, 10);
    trafficJdbcRepository.upsertDaily(third.id(), current, 400, 40, 40, 20);

    statsJdbcRepository.upsertDailyStats(kafka.id(), previous, 8, 1, 1, 0, 2);
    statsJdbcRepository.upsertDailyStats(outbox.id(), previous, 15, 1, 1, 0, 2);
    statsJdbcRepository.upsertDailyStats(third.id(), previous, 30, 1, 1, 0, 2);
    statsJdbcRepository.upsertDailyStats(kafka.id(), current, 10, 1, 1, 0, 2);
    statsJdbcRepository.upsertDailyStats(outbox.id(), current, 20, 1, 1, 0, 2);
    statsJdbcRepository.upsertDailyStats(third.id(), current, 40, 1, 1, 0, 2);
    statsJdbcRepository.replaceContributorLogins(kafka.id(), current, List.of("Alice", " bob "));
    statsJdbcRepository.replaceContributorLogins(outbox.id(), current, List.of("BOB", "carol"));
    statsJdbcRepository.replaceContributorLogins(third.id(), current, List.of("carol", "dave"));

    long visibleQuery =
        searchQueryJdbcRepository.insert(kafka.id(), "visible", "visible", true, 50).id();
    long hiddenQuery =
        searchQueryJdbcRepository.insert(outbox.id(), "hidden", "hidden", true, 50).id();
    succeed(visibleQuery, kafka.id(), previous, 22);
    succeed(visibleQuery, kafka.id(), current, 14);
    succeed(hiddenQuery, outbox.id(), previous, 30);
    succeed(hiddenQuery, outbox.id(), current, 1);
    growthEventJdbcRepository.insertManual(
        kafka.id(),
        current.atStartOfDay(ZoneOffset.UTC).toInstant(),
        "PROMOTION",
        "CUSTOM",
        "Visible",
        null,
        null);
    growthEventJdbcRepository.insertManual(
        outbox.id(),
        current.atStartOfDay(ZoneOffset.UTC).toInstant(),
        "PROMOTION",
        "CUSTOM",
        "Hidden",
        null,
        null);

    jdbcClient
        .sql(
            """
            UPDATE repository
            SET visibility = 'PUBLIC', visibility_verified_at = :verified
            WHERE owner_id = :owner
            """)
        .param("owner", owner.id())
        .param("verified", java.sql.Timestamp.from(Instant.now(clock)))
        .update();
    publicationService.publish(
        kafka.id(), new PublicationService.Policy(true, true, true, true, true, true));
    publicationService.publish(
        outbox.id(), new PublicationService.Policy(true, false, true, false, true, false));
    publicationService.publish(
        third.id(), new PublicationService.Policy(true, true, false, false, true, false));

    DashboardResponse publicDashboard =
        analyticsService.dashboard("1d", "acme", false, Set.of()).response();
    assertThat(publicDashboard.summary().repositories()).isEqualTo(3);
    assertThat(publicDashboard.summary().views().value()).isEqualTo(500);
    assertThat(publicDashboard.summary().views().growthPercent()).isEqualTo(25.0);
    assertThat(publicDashboard.summary().views().coverage().expectedDays()).isEqualTo(2);
    assertThat(publicDashboard.summary().stars().total()).isEqualTo(30);
    assertThat(publicDashboard.summary().stars().change()).isEqualTo(7);
    assertThat(publicDashboard.stats().totals().stars().value()).isEqualTo(30);
    assertThat(publicDashboard.stats().totals().contributors().value()).isEqualTo(3);
    assertThat(
            statsReadService
                .ownerKpi(owner.id(), List.of(kafka.id(), outbox.id()), "1d")
                .metrics()
                .contributors()
                .value())
        .hasToString("3");
    assertThat(publicDashboard.traffic())
        .singleElement()
        .satisfies(point -> {
          assertThat(point.views()).isEqualTo(500);
          assertThat(point.missingRepositories()).isZero();
        });
    assertThat(publicDashboard.repositories())
        .filteredOn(row -> row.id() == outbox.id())
        .singleElement()
        .satisfies(row -> {
          assertThat(row.views()).isNull();
          assertThat(row.stars()).isEqualTo(20);
        });
    assertThat(publicDashboard.repositories())
        .filteredOn(row -> row.id() == third.id())
        .singleElement()
        .satisfies(row -> {
          assertThat(row.views()).isEqualTo(400);
          assertThat(row.stars()).isNull();
        });
    assertThat(publicDashboard.highlights().rankRise().queryName()).isEqualTo("visible");
    assertThat(publicDashboard.highlights().events().count()).isEqualTo(1);
    assertThat(publicDashboard.highlights().events().repositoryId()).isEqualTo(kafka.id());
    PortfolioDashboardService.PortfolioSnapshot publicSnapshot =
        analyticsService.portfolio("1d", false);
    assertThat(publicSnapshot.views()).isEqualTo(500);
    assertThat(publicSnapshot.stars()).isEqualTo(30);
    assertThat(publicSnapshot.table())
        .filteredOn(row -> row.id() == outbox.id())
        .singleElement()
        .satisfies(row -> assertThat(row.views()).isNull());
    assertThat(publicSnapshot.table())
        .filteredOn(row -> row.id() == third.id())
        .singleElement()
        .satisfies(row -> assertThat(row.stars()).isNull());

    DashboardResponse adminDashboard =
        analyticsService.dashboard("1d", "acme", true, Set.of(owner.id())).response();
    assertThat(adminDashboard.summary().views().value()).isEqualTo(700);
    assertThat(adminDashboard.summary().stars().total()).isEqualTo(70);
    assertThat(adminDashboard.stats().totals().contributors().value()).isEqualTo(4);
    assertThat(adminDashboard.highlights().events().count()).isEqualTo(2);
    assertThat(analyticsService.portfolio("1d", true).views()).isEqualTo(700);
    assertThat(analyticsService.portfolio("1d", true).stars()).isEqualTo(70);

    publicationService.publish(
        kafka.id(), new PublicationService.Policy(true, false, false, false, false, false));
    publicationService.publish(
        outbox.id(), new PublicationService.Policy(true, false, false, false, false, false));
    publicationService.publish(
        third.id(), new PublicationService.Policy(true, false, false, false, false, false));
    DashboardResponse noPublishedMetrics =
        analyticsService.dashboard("1d", "acme", false, Set.of()).response();
    assertThat(noPublishedMetrics.summary().views().value()).isNull();
    assertThat(noPublishedMetrics.summary().views().coverage().expectedDays()).isZero();
    assertThat(noPublishedMetrics.summary().stars().total()).isNull();
    assertThat(noPublishedMetrics.stats().totals().stars().value()).isNull();
    assertThat(noPublishedMetrics.stats().totals().contributors().value()).isNull();
    assertThat(noPublishedMetrics.traffic()).isEmpty();
    assertThat(analyticsService.portfolio("1d", false).views()).isNull();
    assertThat(analyticsService.portfolio("1d", false).stars()).isNull();
  }

  @Test
  void portfolioKpiOmitsIncompleteTipSoVsPrevReturns() {
    createRepos();
    LocalDate tip = LocalDate.now(clock).minusDays(1);
    LocalDate from = LocalDate.now(clock).minusDays(6);
    // Complete from..T−2 for both repos; leave tip only on kafka (Portfolio incomplete T−1).
    for (LocalDate date = from; !date.isAfter(tip.minusDays(1)); date = date.plusDays(1)) {
      trafficJdbcRepository.upsertDaily(kafka.id(), date, 10, 4, 1, 1);
      trafficJdbcRepository.upsertDaily(outbox.id(), date, 20, 6, 2, 2);
    }
    trafficJdbcRepository.upsertDaily(kafka.id(), tip, 100, 50, 5, 5);
    // Previous equal-length window (5 published days before from).
    for (int day = 1; day <= 5; day++) {
      LocalDate date = from.minusDays(day);
      trafficJdbcRepository.upsertDaily(kafka.id(), date, 5, 2, 1, 1);
      trafficJdbcRepository.upsertDaily(outbox.id(), date, 5, 2, 1, 1);
    }
    var dashboard = dashboard("7d");
    // Tip dropped → 5 complete days × 2 repos; KPI matches chart window, not partial tip sum.
    assertThat(dashboard.summary().views().coverage().expectedDays()).isEqualTo(10);
    assertThat(dashboard.summary().views().coverage().observedDays()).isEqualTo(10);
    assertThat(dashboard.summary().views().value()).isEqualTo(150L);
    assertThat(dashboard.summary().views().growthPercent()).isEqualTo(200.0);
  }

  private DashboardResponse dashboard(String period) {
    Set<Long> ownerIds =
        repositoryJdbcRepository.findTracked().stream()
            .map(Repository::ownerId)
            .collect(java.util.stream.Collectors.toSet());
    return analyticsService.dashboard(period, null, true, ownerIds).response();
  }
}
