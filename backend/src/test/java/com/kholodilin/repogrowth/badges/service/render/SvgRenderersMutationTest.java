package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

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

class SvgRenderersMutationTest {
  private final StatisticsCardSvgRenderer cards = new StatisticsCardSvgRenderer();
  private final CompactBadgeSvgRenderer compact = new CompactBadgeSvgRenderer();
  private final PortfolioGrowthSvgRenderer portfolio = new PortfolioGrowthSvgRenderer();
  private final TopRepositoriesSvgRenderer top = new TopRepositoriesSvgRenderer();
  private final ViewCounterSvgRenderer views = new ViewCounterSvgRenderer();
  private final ProfileBadgeSvgRenderer profile = new ProfileBadgeSvgRenderer(cards, compact);
  private final RepositoryBadgeSvgRenderer repository =
      new RepositoryBadgeSvgRenderer(cards, compact);

  @Test
  void themeColorsAreConcreteHexForLightDarkAndNull() {
    assertThat(BadgeThemeColors.of(BadgeTheme.LIGHT).background()).isEqualTo("#ffffff");
    assertThat(BadgeThemeColors.of(BadgeTheme.LIGHT).accent()).isEqualTo("#0969da");
    assertThat(BadgeThemeColors.of(BadgeTheme.LIGHT).changePositive()).isEqualTo("#1a7f37");
    assertThat(BadgeThemeColors.of(BadgeTheme.LIGHT).changeNegative()).isEqualTo("#cf222e");
    assertThat(BadgeThemeColors.of(BadgeTheme.DARK).background()).isEqualTo("#0d1117");
    assertThat(BadgeThemeColors.of(BadgeTheme.DARK).accent()).isEqualTo("#58a6ff");
    assertThat(BadgeThemeColors.of(BadgeTheme.DARK).barGreen()).isEqualTo("#3fb950");
    assertThat(BadgeThemeColors.of(BadgeTheme.DARK).changePositive()).isEqualTo("#3fb950");
    assertThat(BadgeThemeColors.of(BadgeTheme.DARK).changeNegative()).isEqualTo("#f85149");
    assertThat(BadgeThemeColors.of(null).background()).isEqualTo("#ffffff");
    assertThat(BadgeThemeColors.of(BadgeTheme.AUTO).background()).isEqualTo("#ffffff");
  }

  @Test
  void badgeSvgEdgeDividersAreThemeAwareAndFullWidth() {
    BadgeThemeColors dark = BadgeThemeColors.of(BadgeTheme.DARK);
    BadgeThemeColors light = BadgeThemeColors.of(BadgeTheme.LIGHT);
    assertThat(BadgeSvgDividers.edgeStroke(dark)).isEqualTo("#ffffff");
    assertThat(BadgeSvgDividers.edgeStroke(light)).isEqualTo("#000000");
    assertThat(BadgeSvgDividers.edge(12, dark, 360))
        .isEqualTo(
            "<line x1=\"0\" y1=\"12\" x2=\"360\" y2=\"12\" stroke=\"#ffffff\" stroke-width=\"1\"/>");
    assertThat(BadgeSvgDividers.edge(20, light, 360))
        .isEqualTo(
            "<line x1=\"0\" y1=\"20\" x2=\"360\" y2=\"20\" stroke=\"#000000\" stroke-width=\"1\"/>");
  }

  @Test
  void statisticsCardCoversOwnerPeriodAndZeroChangeBranches() {
    String ownerOnly =
        cards.render(
            new StatisticsCardModel(
                BadgeType.PROFILE,
                BadgeTheme.LIGHT,
                "Profile statistics",
                "",
                null,
                true,
                true,
                true,
                "acme",
                "",
                "http://localhost:8082/acme",
                List.of(
                    MetricLine.of(BadgeMetric.STARS, 1L, 0L, 0.0d, false, null),
                    MetricLine.withSparkline(
                        BadgeMetric.VIEWS, 2L, null, null, true, "30d", List.of()))));
    assertThat(ownerOnly)
        .contains(">acme</text>")
        .contains(">0%</text>")
        .contains("vs prev.")
        .contains(">Trend</text>")
        .doesNotContain("Dec 1");

    String periodOnly =
        cards.render(
            new StatisticsCardModel(
                BadgeType.REPOSITORY,
                BadgeTheme.DARK,
                "Repository statistics",
                "demo",
                "30d",
                false,
                false,
                false,
                "acme",
                "Dec 1, 2026",
                "http://localhost:8082/acme/demo",
                List.of()));
    assertThat(periodOnly)
        .contains("Last 30 days")
        .contains(">demo</text>")
        .doesNotContain(">acme</text>");
  }

  @Test
  void metricIconPathsAreNonEmptyForEveryMetric() {
    for (BadgeMetric metric : BadgeMetric.values()) {
      assertThat(MetricIconPaths.path(metric)).isNotBlank();
      assertThat(MetricIconPaths.icon(metric, BadgeThemeColors.BAR_GREEN, 20, 6))
          .contains("translate(20.0,6.0)")
          .contains("d=\"" + MetricIconPaths.path(metric) + "\"");
    }
  }

  @Test
  void compactBadgeSeparatorsPeriodMissingAndWidth() {
    MetricLine stars = MetricLine.of(BadgeMetric.STARS, 3L, null, true, "7d");
    MetricLine viewsMissing = MetricLine.of(BadgeMetric.VIEWS, null, null, false, "7d");
    String svg =
        compact.render(
            new CompactBadgeModel(
                BadgeType.REPOSITORY,
                BadgeTheme.LIGHT,
                "7d",
                true,
                "owner",
                List.of(stars, viewsMissing)));
    assertThat(svg)
        .contains(">|</text>")
        .contains("Stars · 7d 3")
        .contains("Views —")
        .contains("fill=\"#3fb950\"")
        .contains("width=\"360\"")
        .contains("height=\"32\"")
        .contains("translate(30.0,8.0)");
  }

  @Test
  void statisticsCardUsesGreenIconsAnd360Width() {
    List<ChartPoint> spark =
        List.of(
            new ChartPoint(LocalDate.of(2024, 1, 1), 1),
            new ChartPoint(LocalDate.of(2024, 1, 2), 5));
    String svg =
        cards.render(
            new StatisticsCardModel(
                BadgeType.PROFILE,
                BadgeTheme.DARK,
                "Profile statistics",
                "",
                "30d",
                true,
                true,
                true,
                "owner",
                "Dec 1, 2026",
                "http://localhost:8082/owner",
                List.of(
                    MetricLine.withSparkline(BadgeMetric.STARS, 10L, 2L, 12.4d, true, "30d", spark),
                    MetricLine.of(BadgeMetric.FORKS, null, null, false, "30d"))));
    assertThat(svg)
        .contains("width=\"360\"")
        .contains("height=\"202\"")
        .contains("href=\"http://localhost:8082/owner\"")
        .contains("Profile statistics")
        .contains("owner · Last 30 days")
        .contains(">Stars</text>")
        .contains(">10</text>")
        .contains(">+12.4%</text>")
        .contains(">—</text>")
        .contains("fill=\"#3fb950\"")
        .contains("fill=\"#0d1117\"")
        .contains("x1=\"0\"")
        .contains("x2=\"360\"")
        .contains("stroke=\"#ffffff\" stroke-width=\"1\"")
        .contains("stroke=\"#30363d\" stroke-width=\"1\"")
        .contains(">Dec 1, 2026</text>")
        .contains("vs prev. 30d")
        .contains(">Trend</text>");
  }

  @Test
  void statisticsCardOmitsChangeAndSparklineWhenDisabled() {
    String svg =
        cards.render(
            new StatisticsCardModel(
                BadgeType.REPOSITORY,
                BadgeTheme.LIGHT,
                "Repository statistics",
                "demo",
                null,
                false,
                false,
                false,
                "owner",
                "Dec 1, 2026",
                "http://localhost:8082/owner/demo",
                List.of(MetricLine.of(BadgeMetric.STARS, 4L, 9L, false, "30d"))));
    assertThat(svg)
        .contains("height=\"180\"")
        .contains("href=\"http://localhost:8082/owner/demo\"")
        .contains(">Repository statistics</text>")
        .contains(">demo</text>")
        .contains("x1=\"0\"")
        .contains("x2=\"360\"")
        .contains("stroke=\"#000000\" stroke-width=\"1\"")
        .doesNotContain("+9")
        .doesNotContain("vs prev.")
        .doesNotContain(">Trend</text>")
        .doesNotContain(">owner</text>");

    String withOwner =
        cards.render(
            new StatisticsCardModel(
                BadgeType.REPOSITORY,
                BadgeTheme.LIGHT,
                "Repository statistics",
                "demo",
                "7d",
                true,
                false,
                true,
                "acme",
                "Dec 1, 2026",
                "http://localhost:8082/acme/demo",
                List.of(MetricLine.of(BadgeMetric.STARS, 4L, -1L, -4.2d, true, "7d"))));
    assertThat(withOwner)
        .contains("height=\"180\"")
        .contains("href=\"http://localhost:8082/acme/demo\"")
        .contains(">demo</text>")
        .contains("acme · Last 7 days")
        .contains(">Stars</text>")
        .contains(">-4.2%</text>")
        .contains("fill=\"#cf222e\"")
        .doesNotContain(">Trend</text>");
  }

  @Test
  void repositoryCardTruncatesLongTitleAndUsesEdgeDividersWithoutOwnerLine() {
    String longTitle =
        "long-named-northstar-primary-leaderboard-fixture-repository-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    String svg =
        cards.render(
            new StatisticsCardModel(
                BadgeType.REPOSITORY,
                BadgeTheme.DARK,
                "Repository statistics",
                longTitle,
                "30d",
                false,
                false,
                true,
                "northstar",
                "Dec 1, 2026",
                "http://localhost:8082/northstar/long",
                List.of(
                    MetricLine.of(BadgeMetric.VIEWS, 7888L, null, true, "30d"),
                    MetricLine.of(BadgeMetric.VISITORS, 3144L, null, true, "30d"))));
    assertThat(svg)
        .contains("...")
        .contains("x1=\"0\"")
        .contains("x2=\"360\"")
        .contains("stroke=\"#ffffff\" stroke-width=\"1\"")
        .contains("stroke=\"#30363d\" stroke-width=\"1\"")
        .contains("Repository statistics")
        .contains("northstar · Last 30 days")
        .contains("fill=\"#58a6ff\"")
        .doesNotContain(longTitle);
  }

  @Test
  void portfolioGrowthExactFrameMissingTotalsAndLabels() {
    String empty =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Portfolio star growth",
                "30d",
                "Last 30 days",
                "owner",
                true,
                "http://localhost:8082/owner",
                null,
                null,
                PortfolioGrowthConfig.Mode.TOTAL_STARS,
                List.of(),
                List.of("ignored")));
    assertThat(empty)
        .contains("width=\"360\"")
        .contains("height=\"284\"")
        .contains("href=\"http://localhost:8082/owner\"")
        .contains("owner · Portfolio star growth")
        .contains("total —")
        .contains("gained —")
        .contains("stroke=\"#3fb950\"");

    String labeled =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.DARK,
                "Portfolio stars gained",
                "all",
                "All time",
                "owner",
                false,
                "http://localhost:8082/owner",
                100L,
                5L,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 1), 10),
                    new ChartPoint(LocalDate.of(2024, 1, 2), 20)),
                List.of("1 Jan", "", "2 Jan")));
    assertThat(labeled)
        .contains("height=\"264\"")
        .contains(">Portfolio stars gained</text>")
        .doesNotContain("owner ·")
        .contains("total 100")
        .contains("gained +5")
        .contains(">1 Jan</text>")
        .contains(">2 Jan</text>")
        .contains("x=\"30.0\"")
        .contains("x=\"330.0\"")
        .contains("y=\"222\"")
        .contains("fill=\"#0d1117\"");

    String single =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Portfolio star growth",
                "7d",
                "Last 7 days",
                "",
                true,
                "",
                1L,
                0L,
                PortfolioGrowthConfig.Mode.TOTAL_STARS,
                List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1)),
                List.of("1 Jan")));
    assertThat(single).contains("height=\"264\"").contains("x=\"30.0\"").contains(">1 Jan</text>");
  }

  @Test
  void topRepositoriesA6LayoutAndToggleFlags() {
    List<TopRepoItem> items =
        List.of(
            new TopRepoItem(1L, "one", "", "", "#000", 10, 0, 10L, "Stars", List.of()),
            new TopRepoItem(2L, "two", "", "", "#000", 5, 0, 5L, "Stars", List.of()));
    String svg =
        top.render(BadgeTestSupport.topModelFlags(BadgeTheme.LIGHT, true, true, true, items));
    assertThat(svg)
        .contains("width=\"360\"")
        .contains(">1</text>")
        .contains(">2</text>")
        .contains("acme · Last 30 days")
        .contains("Across 5 repositories")
        .contains("fill=\"#3fb950\"")
        .contains("stroke=\"#000000\" stroke-width=\"1\"")
        .contains("href=\"http://localhost:8082/acme/one?tab=stats\"");

    String noOwner =
        top.render(BadgeTestSupport.topModelFlags(BadgeTheme.DARK, false, true, true, items));
    assertThat(noOwner).doesNotContain("acme ·");

    String noSummary =
        top.render(BadgeTestSupport.topModelFlags(BadgeTheme.LIGHT, true, false, true, items));
    assertThat(noSummary).doesNotContain("Across ");

    String noBars =
        top.render(BadgeTestSupport.topModelFlags(BadgeTheme.LIGHT, true, true, false, items));
    assertThat(noBars)
        .doesNotContain("rx=\"3\" fill=\"#eaeef2\"")
        .doesNotContain("rx=\"3\" fill=\"#3fb950\"")
        .contains("href=\"http://localhost:8082/acme/one?tab=stats\"");
  }

  @Test
  void viewCounterWidthUsesLabelAndValueLengths() {
    String shortSvg = views.render(new ViewCounterModel(BadgeTheme.LIGHT, "Views", 9));
    assertThat(shortSvg).contains("height=\"28\"").contains(">9</text>");
  }

  @Test
  void profileAndRepositoryDelegateOnlyMatchingModels() {
    CompactBadgeModel compactModel =
        new CompactBadgeModel(
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            "30d",
            true,
            "owner",
            List.of(MetricLine.of(BadgeMetric.STARS, 1L, null, false, "30d")));
    StatisticsCardModel cardModel =
        new StatisticsCardModel(
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            "Profile statistics",
            "",
            "30d",
            false,
            false,
            true,
            "owner",
            "Dec 1, 2026",
            "http://localhost:8082/owner",
            List.of(MetricLine.of(BadgeMetric.STARS, 2L, null, false, "30d")));
    assertThat(profile.render(compactModel)).contains("height=\"32\"");
    assertThat(profile.render(cardModel)).contains("width=\"360\"");
    assertThat(repository.render(compactModel)).contains("height=\"32\"");
    assertThat(repository.render(cardModel)).contains("width=\"360\"");
  }

  @Test
  void everyMetricIconRenderedInStatisticsCard() {
    List<MetricLine> lines =
        Arrays.stream(BadgeMetric.values())
            .map(m -> MetricLine.of(m, 1L, 1L, true, "30d"))
            .toList();
    String svg =
        cards.render(
            new StatisticsCardModel(
                BadgeType.PROFILE,
                BadgeTheme.LIGHT,
                "Profile statistics",
                "",
                "30d",
                true,
                false,
                true,
                "owner",
                "Dec 1, 2026",
                "http://localhost:8082/owner",
                lines));
    for (BadgeMetric metric : BadgeMetric.values()) {
      assertThat(svg).contains(MetricIconPaths.path(metric));
    }
  }
}
