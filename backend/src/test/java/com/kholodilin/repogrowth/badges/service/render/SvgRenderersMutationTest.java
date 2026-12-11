package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import com.kholodilin.repogrowth.badges.util.render.BadgeSvgDividers;
import com.kholodilin.repogrowth.badges.util.render.MetricIconPaths;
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
        .contains(">owner</text>")
        .contains(">Last 30 days · Dec 1, 2026</text>")
        .doesNotContain("owner · Last 30 days")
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
        .contains("height=\"162\"")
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
        .contains(">acme</text>")
        .contains(">Last 7 days · Dec 1, 2026</text>")
        .doesNotContain("acme · Last 7 days")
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
        .contains(">northstar</text>")
        .contains(">Last 30 days · Dec 1, 2026</text>")
        .doesNotContain("northstar · Last 30 days")
        .contains("fill=\"#58a6ff\"")
        .doesNotContain(longTitle);
  }

  @Test
  void portfolioGrowthExactFrameMissingTotalsAndLabels() {
    String empty =
        portfolio.render(
            PortfolioGrowthModels.model(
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
        .contains("href=\"http://localhost:8082/owner\"")
        .contains(">Portfolio star growth</text>")
        .contains(">owner</text>")
        .contains("total stars")
        .contains("net change")
        .contains("No history yet")
        .contains("stroke=\"#000000\" stroke-width=\"1\"");

    String labeled =
        portfolio.render(
            PortfolioGrowthModels.model(
                BadgeTheme.DARK,
                "Daily star gains",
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
                List.of("1 Jan", "2 Jan")));
    assertThat(labeled)
        .contains(">Daily star gains</text>")
        .doesNotContain(">owner</text>")
        .contains("net stars")
        .contains("total stars")
        .contains(">1 Jan</text>")
        .contains(">2 Jan</text>")
        .contains("fill=\"#0d1117\"")
        .contains("stroke=\"#ffffff\" stroke-width=\"1\"");

    String single =
        portfolio.render(
            PortfolioGrowthModels.model(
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
    assertThat(single).contains("width=\"360\"").contains(">1 Jan</text>");
  }

  @Test
  void portfolioGrowthCoversRangeCaptionAxesAndSignedBars() {
    String withAxes =
        portfolio.render(
            new com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Weekly star gains",
                "90d",
                "Last 90 days",
                "Jan–Mar",
                "acme",
                true,
                "http://localhost:8082/acme",
                "",
                50L,
                -12L,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping.WEEKLY,
                "Weekly change.",
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 1), -5),
                    new ChartPoint(LocalDate.of(2024, 1, 8), 0),
                    new ChartPoint(LocalDate.of(2024, 1, 15), 8)),
                List.of("1 Jan", "", "15 Jan"),
                List.of("8", "", "-5")));
    assertThat(withAxes)
        .contains(">Weekly star gains</text>")
        .contains(">acme</text>")
        .contains(">Last 90 days</text>")
        .doesNotContain(">Jan–Mar</text>")
        .contains(">Weekly change.</text>")
        .contains(">8</text>")
        .contains(">-5</text>")
        .contains(">1 Jan</text>")
        .contains(">15 Jan</text>")
        .contains("net stars")
        .doesNotContain("Dec 1, 2026");

    String allNegative =
        portfolio.render(
            new com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel(
                BadgeTheme.DARK,
                "Daily star gains",
                "7d",
                "",
                "this week",
                "owner",
                false,
                "http://localhost:8082/owner",
                "Dec 2, 2026",
                null,
                null,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping.DAILY,
                "Daily change.",
                List.of(
                    new ChartPoint(LocalDate.of(2024, 2, 1), -3),
                    new ChartPoint(LocalDate.of(2024, 2, 2), -1)),
                List.of("1 Feb", "2 Feb"),
                List.of("0")));
    assertThat(allNegative)
        .contains(">Daily star gains</text>")
        .doesNotContain(">this week</text>")
        .contains(">0</text>")
        .contains(">—</text>")
        .contains(">Dec 2, 2026</text>")
        .doesNotContain(">owner</text>");

    String negativeTotal =
        portfolio.render(
            new com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Portfolio star growth",
                "30d",
                "Last 30 days",
                "",
                "solo",
                true,
                "http://localhost:8082/solo",
                "Dec 3, 2026",
                9L,
                -4L,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.TOTAL_STARS,
                com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping.DAILY,
                "",
                List.of(
                    new ChartPoint(LocalDate.of(2024, 3, 1), 5),
                    new ChartPoint(LocalDate.of(2024, 3, 2), 9),
                    new ChartPoint(LocalDate.of(2024, 3, 3), 9)),
                List.of("1 Mar", "2 Mar", "3 Mar"),
                List.of()));
    assertThat(negativeTotal)
        .contains("total stars")
        .contains("net change")
        .contains(">-4</text>")
        .contains("text-anchor=\"middle\"");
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
        .contains(">acme</text>")
        .contains(">Last 30 days · 30 Nov 2026</text>")
        .doesNotContain("acme · Last 30 days")
        .contains("Across 5 repositories")
        .contains("fill=\"#3fb950\"")
        .contains("stroke=\"#000000\" stroke-width=\"1\"")
        .contains("href=\"http://localhost:8082/acme/one?tab=stats\"");

    String noOwner =
        top.render(BadgeTestSupport.topModelFlags(BadgeTheme.DARK, false, true, true, items));
    assertThat(noOwner)
        .doesNotContain(">acme</text>")
        .contains(">Last 30 days · 30 Nov 2026</text>");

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
