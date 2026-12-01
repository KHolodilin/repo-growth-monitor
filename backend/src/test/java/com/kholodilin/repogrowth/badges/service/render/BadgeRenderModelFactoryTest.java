package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BadgeRenderModelFactoryTest {
  @Test
  void mapsSnapshotVariantsAndXLabels() {
    BadgeRenderModelFactory factory =
        new BadgeRenderModelFactory(BadgeTestSupport.FIXED_CLOCK, testEmbeds());
    ProfileBadgeConfig compact =
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT, List.of(BadgeMetric.STARS), false, false, true, true);
    BadgeMetricsSnapshot snapshot =
        new BadgeMetricsSnapshot(
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            "owner",
            null,
            compact,
            Map.of(BadgeMetric.STARS, BadgeMetricsSnapshot.MetricValue.of(3L, 1L)),
            Map.of(),
            List.of(),
            null,
            null,
            List.of(),
            0,
            9L,
            false);
    assertThat(factory.from(snapshot)).isInstanceOf(CompactBadgeModel.class);

    BadgeMetricsSnapshot portfolio =
        new BadgeMetricsSnapshot(
            BadgeType.PORTFOLIO_GROWTH,
            BadgeTheme.DARK,
            Period.D7,
            "owner",
            null,
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.TOTAL_STARS, true),
            Map.of(),
            Map.of(),
            List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1)),
            1L,
            0L,
            List.of(),
            0,
            0L,
            true);
    assertThat(factory.from(portfolio)).isInstanceOf(PortfolioGrowthModel.class);

    assertThat(
            factory.from(
                new BadgeMetricsSnapshot(
                    BadgeType.TOP_REPOSITORIES,
                    BadgeTheme.LIGHT,
                    Period.ALL,
                    "owner",
                    null,
                    TopRepositoriesConfig.defaults(),
                    Map.of(),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(),
                    0,
                    0L,
                    true)))
        .isInstanceOf(TopRepositoriesModel.class);

    assertThat(
            BadgeRenderModelFactory.xLabels(
                Period.D30,
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 1), 1),
                    new ChartPoint(LocalDate.of(2024, 1, 2), 2),
                    new ChartPoint(LocalDate.of(2024, 1, 3), 3))))
        .isNotEmpty();
  }

  private static EmbedCodeExporter testEmbeds() {
    return new EmbedCodeExporter(
        new AppSettings("UTC", "http://localhost:8082", null),
        new BadgesSettings(null, 100, java.time.Duration.ofMinutes(1), 1000, 30));
  }
}
