package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SvgRenderersExtendedTest {
  @Test
  void coversIconBranchesWrongModelsSeparatorsAndSparklines() {
    StatisticsCardSvgRenderer cards = new StatisticsCardSvgRenderer();
    CompactBadgeSvgRenderer compact = new CompactBadgeSvgRenderer();
    ProfileBadgeSvgRenderer profile = new ProfileBadgeSvgRenderer(cards, compact);
    RepositoryBadgeSvgRenderer repository = new RepositoryBadgeSvgRenderer(cards, compact);
    PortfolioGrowthSvgRenderer portfolio = new PortfolioGrowthSvgRenderer();
    TopRepositoriesSvgRenderer top = new TopRepositoriesSvgRenderer();
    ViewCounterSvgRenderer views = new ViewCounterSvgRenderer();
    SvgBadgeRendererRegistry registry =
        new SvgBadgeRendererRegistry(List.of(profile, repository, portfolio, top, views));

    List<MetricLine> allMetrics =
        Arrays.stream(BadgeMetric.values())
            .map(m -> MetricLine.of(m, 1L, 1L, true, "30d"))
            .toList();
    String card =
        cards.render(
            new StatisticsCardModel(
                BadgeType.PROFILE,
                BadgeTheme.DARK,
                "owner",
                "Profile",
                "30d",
                true,
                true,
                true,
                "owner",
                allMetrics));
    assertThat(card).contains("path").contains("fill=\"#3fb950\"");

    assertThat(
            compact.render(
                new CompactBadgeModel(
                    BadgeType.REPOSITORY,
                    BadgeTheme.LIGHT,
                    "7d",
                    true,
                    "owner",
                    List.of(
                        MetricLine.withSparkline(
                            BadgeMetric.STARS,
                            3L,
                            null,
                            false,
                            "7d",
                            List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1)))))))
        .contains("3");

    assertThatThrownBy(() -> top.render(new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            views.render(
                new CompactBadgeModel(
                    BadgeType.PROFILE, BadgeTheme.LIGHT, "30d", true, "owner", List.of())))
        .isInstanceOf(IllegalArgumentException.class);

    String longName = "x".repeat(80);
    String topSvg =
        top.render(
            BadgeTestSupport.topModel(
                BadgeTheme.DARK,
                "Top repositories",
                "30d",
                "acme",
                false,
                false,
                false,
                List.of(
                    new TopRepoItem(
                        1L, longName, "", "", "#000", 10, 0, 10L, "Stars", List.of()),
                    new TopRepoItem(2L, "two", "", "", "#000", 5, 0, 5L, "Stars", List.of()))));
    assertThat(topSvg)
        .contains("width=\"360\"")
        .contains("...")
        .contains("two")
        .contains("fill=\"#58a6ff\"")
        .contains("href=\"https://github.com/acme/" + longName + "\"")
        .doesNotContain("fill=\"#58a6ff\">" + longName);

    assertThat(
            portfolio.render(
                new PortfolioGrowthModel(
                    BadgeTheme.DARK,
                    "Portfolio stars gained",
                    "all",
                    "All time",
                    "owner",
                    true,
                    null,
                    null,
                    PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                    List.of(),
                    List.of())))
        .contains("Portfolio stars gained");

    assertThat(
            registry.render(BadgeType.VIEW_COUNTER, new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .contains("x");
  }
}