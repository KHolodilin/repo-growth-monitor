package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class BadgeRenderModelFactoryMutationTest {
  private final BadgeRenderModelFactory factory =
      new BadgeRenderModelFactory(BadgeTestSupport.FIXED_CLOCK, testEmbeds());

  @Test
  void xLabelsUseExactStepsPerPeriod() {
    List<ChartPoint> twenty =
        IntStream.range(0, 20)
            .mapToObj(i -> new ChartPoint(LocalDate.of(2024, 1, 1).plusDays(i), (long) i))
            .toList();

    List<String> d7 = BadgeRenderModelFactory.xLabels(Period.D7, twenty);
    assertThat(d7).hasSize(20).allMatch(s -> !s.isEmpty()); // step=1 → every index labeled

    List<String> d30 = BadgeRenderModelFactory.xLabels(Period.D30, twenty);
    // step = max(1, 20/5)=4 → labels at 0,4,8,12,16,19
    assertThat(nonEmptyIndexes(d30)).containsExactly(0, 4, 8, 12, 16, 19);

    List<String> d90 = BadgeRenderModelFactory.xLabels(Period.D90, twenty);
    // step = max(1, 20/4)=5 → 0,5,10,15,19
    assertThat(nonEmptyIndexes(d90)).containsExactly(0, 5, 10, 15, 19);

    List<String> all = BadgeRenderModelFactory.xLabels(Period.ALL, twenty);
    // step = max(1, 20/6)=3 → 0,3,6,9,12,15,18,19 ; MONTH formatter
    assertThat(nonEmptyIndexes(all)).containsExactly(0, 3, 6, 9, 12, 15, 18, 19);
    assertThat(all.getFirst()).isEqualTo("Jan 2024");

    List<String> y1 = BadgeRenderModelFactory.xLabels(Period.Y1, twenty);
    // default branch: step = max(1, 20/5)=4
    assertThat(nonEmptyIndexes(y1)).containsExactly(0, 4, 8, 12, 16, 19);

    List<String> d1 = BadgeRenderModelFactory.xLabels(Period.D1, twenty);
    assertThat(nonEmptyIndexes(d1)).containsExactly(0, 4, 8, 12, 16, 19);

    assertThat(BadgeRenderModelFactory.xLabels(Period.D30, List.of(twenty.getFirst())))
        .containsExactly("1 Jan");
  }

  @Test
  void metricLinesShowPeriodOnlyForTrafficAndStarsGainedAndHonorMiniCharts() {
    ProfileBadgeConfig config =
        new ProfileBadgeConfig(
            BadgeFormat.STATISTICS_CARD,
            List.of(BadgeMetric.STARS, BadgeMetric.STARS_GAINED, BadgeMetric.VIEWS),
            true,
            true,
            false,
            true);
    List<ChartPoint> spark = List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1));
    StatisticsCardModel withCharts =
        (StatisticsCardModel)
            factory.from(
                snapshot(
                    BadgeType.PROFILE,
                    Period.D30,
                    config,
                    Map.of(
                        BadgeMetric.STARS, BadgeMetricsSnapshot.MetricValue.of(3L, 1L),
                        BadgeMetric.STARS_GAINED, BadgeMetricsSnapshot.MetricValue.of(2L, null),
                        BadgeMetric.VIEWS, BadgeMetricsSnapshot.MetricValue.of(9L, null)),
                    Map.of(BadgeMetric.STARS, spark, BadgeMetric.VIEWS, spark),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0L));
    assertThat(withCharts.metrics())
        .extracting(MetricLine::showPeriod)
        .containsExactly(false, true, true);
    assertThat(withCharts.metrics().getFirst().sparkline()).hasSize(1);

    ProfileBadgeConfig noCharts =
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT, List.of(BadgeMetric.STARS), false, false, false, true);
    CompactBadgeModel compact =
        (CompactBadgeModel)
            factory.from(
                snapshot(
                    BadgeType.PROFILE,
                    Period.D7,
                    noCharts,
                    Map.of(BadgeMetric.STARS, BadgeMetricsSnapshot.MetricValue.of(1L, null)),
                    Map.of(BadgeMetric.STARS, spark),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0L));
    assertThat(compact.metrics().getFirst().sparkline()).isEmpty();
  }

  @Test
  void portfolioTitlesAndTopFlagsAndNullRepoName() {
    PortfolioGrowthModel total =
        (PortfolioGrowthModel)
            factory.from(
                snapshot(
                    BadgeType.PORTFOLIO_GROWTH,
                    Period.D30,
                    new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.TOTAL_STARS, true),
                    Map.of(),
                    Map.of(),
                    List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1)),
                    10L,
                    2L,
                    List.of(),
                    0L));
    assertThat(total.title()).isEqualTo("Portfolio star growth");

    PortfolioGrowthModel gained =
        (PortfolioGrowthModel)
            factory.from(
                snapshot(
                    BadgeType.PORTFOLIO_GROWTH,
                    Period.D30,
                    new PortfolioGrowthConfig(
                        PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true),
                    Map.of(),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0L));
    assertThat(gained.title()).isEqualTo("Portfolio stars gained");

    PortfolioGrowthModel views =
        (PortfolioGrowthModel)
            factory.from(
                snapshot(
                    BadgeType.PORTFOLIO_GROWTH,
                    Period.D30,
                    new PortfolioGrowthConfig(
                        PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.VIEWS),
                    Map.of(),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0L));
    assertThat(views.title()).isEqualTo("Portfolio views growth");
    assertThat(gained.xLabels()).isEmpty();

    TopRepositoriesModel top =
        (TopRepositoriesModel)
            factory.from(
                snapshot(
                    BadgeType.TOP_REPOSITORIES,
                    Period.D30,
                    new TopRepositoriesConfig(
                        3,
                        TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                        BadgeMetric.STARS,
                        List.of(),
                        true,
                        false,
                        true,
                        true,
                        false,
                        true,
                        true,
                        true),
                    Map.of(),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0L));
    assertThat(top.showDescription()).isTrue();
    assertThat(top.showLanguage()).isFalse();
    assertThat(top.showMiniCharts()).isTrue();
    assertThat(top.ownerLogin()).isEqualTo("owner");

    StatisticsCardModel repo =
        (StatisticsCardModel)
            factory.from(
                snapshot(
                    BadgeType.REPOSITORY,
                    Period.D30,
                    new RepositoryBadgeConfig(
                        BadgeFormat.STATISTICS_CARD,
                        List.of(BadgeMetric.STARS),
                        false,
                        false,
                        true),
                    Map.of(),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0L,
                    "owner",
                    null));
    assertThat(repo.title()).isEqualTo("Repository statistics");
    assertThat(repo.repositoryName()).isEmpty();
    assertThat(repo.ownerLogin()).isEqualTo("owner");
  }

  private static List<Integer> nonEmptyIndexes(List<String> labels) {
    return IntStream.range(0, labels.size()).filter(i -> !labels.get(i).isEmpty()).boxed().toList();
  }

  private static BadgeMetricsSnapshot snapshot(
      BadgeType type,
      Period period,
      com.kholodilin.repogrowth.badges.model.config.BadgeConfig config,
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      List<ChartPoint> portfolioPoints,
      Long portfolioTotal,
      Long portfolioGained,
      List<com.kholodilin.repogrowth.badges.model.render.TopRepoItem> top,
      long profileViews) {
    return snapshot(
        type,
        period,
        config,
        metrics,
        sparklines,
        portfolioPoints,
        portfolioTotal,
        portfolioGained,
        top,
        profileViews,
        "owner",
        "demo");
  }

  private static BadgeMetricsSnapshot snapshot(
      BadgeType type,
      Period period,
      com.kholodilin.repogrowth.badges.model.config.BadgeConfig config,
      Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics,
      Map<BadgeMetric, List<ChartPoint>> sparklines,
      List<ChartPoint> portfolioPoints,
      Long portfolioTotal,
      Long portfolioGained,
      List<com.kholodilin.repogrowth.badges.model.render.TopRepoItem> top,
      long profileViews,
      String owner,
      String repoName) {
    return new BadgeMetricsSnapshot(
        type,
        BadgeTheme.LIGHT,
        period,
        owner,
        repoName,
        config,
        metrics,
        sparklines,
        portfolioPoints,
        portfolioTotal,
        portfolioGained,
        top,
        0,
        profileViews,
        true);
  }

  private static EmbedCodeExporter testEmbeds() {
    return new EmbedCodeExporter(
        new AppSettings("UTC", "http://localhost:8082", null),
        new BadgesSettings(null, 100, java.time.Duration.ofMinutes(1), 1000, 30));
  }
}
