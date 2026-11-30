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
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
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
                allMetrics));
    assertThat(card).contains("path");

    assertThat(
            compact.render(
                new CompactBadgeModel(
                    BadgeType.REPOSITORY,
                    BadgeTheme.LIGHT,
                    "7d",
                    List.of(
                        MetricLine.withSparkline(
                            BadgeMetric.STARS,
                            3L,
                            null,
                            false,
                            "7d",
                            List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1)))))))
        .contains("3");

    assertThat(
            profile.render(
                new CompactBadgeModel(
                    BadgeType.PROFILE,
                    BadgeTheme.LIGHT,
                    "30d",
                    List.of(MetricLine.of(BadgeMetric.STARS, 1L, null, false, "30d")))))
        .contains("1");
    assertThat(
            profile.render(
                new StatisticsCardModel(
                    BadgeType.PROFILE,
                    BadgeTheme.LIGHT,
                    "owner",
                    "Profile",
                    "30d",
                    false,
                    false,
                    List.of(MetricLine.of(BadgeMetric.STARS, 2L, null, false, "30d")))))
        .contains("2");
    assertThat(
            repository.render(
                new CompactBadgeModel(
                    BadgeType.REPOSITORY,
                    BadgeTheme.DARK,
                    "30d",
                    List.of(MetricLine.of(BadgeMetric.VIEWS, null, null, true, "30d")))))
        .contains("—");
    assertThat(
            repository.render(
                new StatisticsCardModel(
                    BadgeType.REPOSITORY,
                    BadgeTheme.LIGHT,
                    "owner/demo",
                    "Repository",
                    "30d",
                    true,
                    false,
                    List.of(MetricLine.of(BadgeMetric.STARS, 4L, 1L, false, "30d")))))
        .contains("4");

    assertThatThrownBy(() -> cards.render(new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> compact.render(new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> profile.render(new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> repository.render(new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> portfolio.render(new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> top.render(new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            views.render(
                new CompactBadgeModel(BadgeType.PROFILE, BadgeTheme.LIGHT, "30d", List.of())))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new SvgBadgeRendererRegistry(List.of())
                .render(BadgeType.PROFILE, new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);

    // Two wrap lines × 48 chars; remainder is truncated with "...".
    String longDesc = "x".repeat(110);
    String topSvg =
        top.render(
            new TopRepositoriesModel(
                BadgeTheme.DARK,
                "Top repositories",
                "30d",
                "acme",
                true,
                true,
                true,
                List.of(
                    new TopRepoItem(
                        1L,
                        "one",
                        longDesc,
                        "Java",
                        "#b07219",
                        10,
                        1,
                        10L,
                        "Stars",
                        List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1))),
                    new TopRepoItem(
                        2L, "two", "short", "Go", "#00add8", 5, 0, null, "Stars", List.of()))));
    assertThat(topSvg)
        .contains("Top repositories (30d)")
        .contains("...")
        .contains("x".repeat(48))
        .doesNotContain(longDesc)
        .contains("one")
        .contains("two")
        .contains("href=\"https://github.com/acme/one\"")
        .contains("xlink:href=\"https://github.com/acme/two\"")
        .contains("rx=\"6\"")
        .contains("fill=\"#58a6ff\"")
        .doesNotContain("width=\"100%\"");

    assertThat(
            portfolio.render(
                new PortfolioGrowthModel(
                    BadgeTheme.DARK,
                    "Portfolio stars gained",
                    "all",
                    null,
                    null,
                    PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                    List.of(),
                    List.of())))
        .contains("Portfolio stars gained");
  }
}
