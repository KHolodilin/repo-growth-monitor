package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class BadgeRenderModelFactoryExtendedTest {
  @Test
  void mapsRepositoryCardViewCounterGainedLabelsAndNullRepoName() {
    BadgeRenderModelFactory factory = new BadgeRenderModelFactory(BadgeTestSupport.FIXED_CLOCK);

    RepositoryBadgeConfig repo =
        new RepositoryBadgeConfig(
            BadgeFormat.STATISTICS_CARD,
            List.of(BadgeMetric.STARS, BadgeMetric.VIEWS),
            true,
            true,
            true);
    StatisticsCardModel card =
        (StatisticsCardModel)
            factory.from(
                new BadgeMetricsSnapshot(
                    BadgeType.REPOSITORY,
                    BadgeTheme.LIGHT,
                    Period.D90,
                    "owner",
                    null,
                    repo,
                    Map.of(BadgeMetric.STARS, BadgeMetricsSnapshot.MetricValue.of(3L, 1L)),
                    Map.of(BadgeMetric.STARS, List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1))),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0,
                    0L,
                    false));
    assertThat(card.title()).isEqualTo("owner");
    assertThat(card.subtitle()).isEqualTo("Repository");

    ProfileBadgeConfig profile =
        new ProfileBadgeConfig(
            BadgeFormat.STATISTICS_CARD, List.of(BadgeMetric.STARS), true, true, true, true);
    StatisticsCardModel profileCard =
        (StatisticsCardModel)
            factory.from(
                new BadgeMetricsSnapshot(
                    BadgeType.PROFILE,
                    BadgeTheme.LIGHT,
                    Period.D30,
                    "owner",
                    null,
                    profile,
                    Map.of(
                        BadgeMetric.STARS,
                        BadgeMetricsSnapshot.MetricValue.of(1L, null),
                        BadgeMetric.PROFILE_VIEWS,
                        BadgeMetricsSnapshot.MetricValue.of(9L, null)),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0,
                    9L,
                    true));
    assertThat(profileCard.metrics())
        .extracting(m -> m.metric())
        .contains(BadgeMetric.PROFILE_VIEWS);

    assertThat(
            factory.from(
                new BadgeMetricsSnapshot(
                    BadgeType.VIEW_COUNTER,
                    BadgeTheme.DARK,
                    Period.D30,
                    "owner",
                    null,
                    ViewCounterConfig.defaults(),
                    Map.of(),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0,
                    12L,
                    true)))
        .isInstanceOf(ViewCounterModel.class);

    PortfolioGrowthModel gained =
        (PortfolioGrowthModel)
            factory.from(
                new BadgeMetricsSnapshot(
                    BadgeType.PORTFOLIO_GROWTH,
                    BadgeTheme.LIGHT,
                    Period.ALL,
                    "owner",
                    null,
                    new PortfolioGrowthConfig(
                        PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true),
                    Map.of(),
                    Map.of(),
                    IntStream.range(0, 12)
                        .mapToObj(
                            i -> new ChartPoint(LocalDate.of(2024, 1, 1).plusDays(i), (long) i))
                        .toList(),
                    10L,
                    5L,
                    List.of(),
                    0,
                    0L,
                    true));
    assertThat(gained.title()).contains("gained");
    assertThat(gained.xLabels()).isNotEmpty();

    assertThat(BadgeRenderModelFactory.xLabels(Period.D7, List.of())).isEmpty();
    assertThat(BadgeRenderModelFactory.xLabels(Period.D7, null)).isEmpty();
    List<ChartPoint> many =
        IntStream.range(0, 20)
            .mapToObj(i -> new ChartPoint(LocalDate.of(2024, 1, 1).plusDays(i), (long) i))
            .toList();
    assertThat(BadgeRenderModelFactory.xLabels(Period.D7, many)).isNotEmpty();
    assertThat(BadgeRenderModelFactory.xLabels(Period.D90, many)).isNotEmpty();
    assertThat(BadgeRenderModelFactory.xLabels(Period.ALL, many)).isNotEmpty();
    assertThat(BadgeRenderModelFactory.xLabels(Period.Y1, many)).isNotEmpty();
  }
}
