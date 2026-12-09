package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.badges.util.render.GitHubMarkSvg;
import com.kholodilin.repogrowth.badges.util.render.MetricIconPaths;
import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Exact geometry / branch assertions aimed at PIT survivors in {@code badges.service.render}. */
class RenderLayerMutationKillTest {
  private final PortfolioGrowthSvgRenderer portfolio = new PortfolioGrowthSvgRenderer();
  private final StatisticsCardSvgRenderer cards = new StatisticsCardSvgRenderer();
  private final CompactBadgeSvgRenderer compact = new CompactBadgeSvgRenderer();
  private final ViewCounterSvgRenderer views = new ViewCounterSvgRenderer();
  private final ProfileBadgeSvgRenderer profile = new ProfileBadgeSvgRenderer(cards, compact);
  private final RepositoryBadgeSvgRenderer repository =
      new RepositoryBadgeSvgRenderer(cards, compact);
  private final TopRepositoriesHtmlRenderer topHtml = new TopRepositoriesHtmlRenderer();
  private final BadgeRenderModelFactory factory =
      new BadgeRenderModelFactory(BadgeTestSupport.FIXED_CLOCK, testEmbeds());

  @Test
  void viewCounterWidthFormulaAndValueAnchorAreExact() {
    // formatExact(123456789) → "123,456,789" (11 chars); label "Profile views" (13)
    // width = max(140, 40 + 13*7 + 11*8) = 219; value x = width - 12 = 207
    String svg =
        views.render(new ViewCounterModel(BadgeTheme.LIGHT, "Profile views", 123_456_789L));
    assertThat(svg)
        .contains("width=\"219\"")
        .contains("viewBox=\"0 0 219 28\"")
        .contains("x=\"207\"")
        .contains(">123,456,789</text>")
        .contains(">Profile views</text>");
  }

  @Test
  void githubMarkAndMetricIconScalesUseSizeOverSixteen() {
    String mark = GitHubMarkSvg.mark("#24292f", 10, 8, 14);
    assertThat(mark)
        .startsWith("<g transform=\"translate(10.0,8.0) scale(0.875)\"><path fill=\"#24292f\" d=\"")
        .endsWith("\"/></g>")
        .contains("M8 0C3.58 0 0 3.58 0 8c0 3.54");

    assertThat(MetricIconPaths.icon(BadgeMetric.STARS, "#1a7f37", 30, 8, 14))
        .contains("translate(30.0,8.0) scale(0.875)")
        .contains("d=\"" + MetricIconPaths.path(BadgeMetric.STARS) + "\"");

    String compactSvg =
        compact.render(
            new CompactBadgeModel(
                BadgeType.PROFILE,
                BadgeTheme.LIGHT,
                "7d",
                true,
                "owner",
                List.of(MetricLine.of(BadgeMetric.STARS, 3L, null, true, "7d"))));
    assertThat(compactSvg)
        .contains("translate(10.0,8.0) scale(0.875)")
        .contains("translate(30.0,8.0) scale(0.875)");
  }

  @Test
  void portfolioMetaSummaryAndGridUseExactCoordinates() {
    String svg =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Daily star gains",
                "7d",
                "Last 7 days",
                "",
                "acme",
                true,
                "http://localhost:8082/acme",
                "Dec 1, 2026",
                40L,
                7L,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                PortfolioGrowthGrouping.DAILY,
                "Daily change.",
                List.of(
                    new ChartPoint(LocalDate.of(2024, 2, 1), 1),
                    new ChartPoint(LocalDate.of(2024, 2, 2), 2)),
                List.of("1 Feb", "2 Feb"),
                List.of("2", "0", "1")));

    assertThat(svg)
        // header owner only (period moved to footer; range removed)
        .contains("x=\"16\" y=\"44\"")
        .contains(">acme</text>")
        .contains(">Last 7 days · Dec 1, 2026</text>")
        .doesNotContain("<text x=\"50\" y=\"44\"")
        .doesNotContain("<text x=\"60\" y=\"44\"")
        // summary: +7@16, net stars@52, 40@131, total stars@153
        .contains("<text x=\"16\" y=\"66\"")
        .contains(">+7</text>")
        .contains("<text x=\"52\" y=\"66\"")
        .contains(">net stars</text>")
        .contains("<text x=\"131\" y=\"66\"")
        .contains(">40</text>")
        .contains("<text x=\"153\" y=\"66\"")
        .contains(">total stars</text>")
        // grid horizontals / verticals at chartTop=122
        .contains("x1=\"40\" y1=\"122\" x2=\"344\" y2=\"122\"")
        .contains("x1=\"40\" y1=\"177\" x2=\"344\" y2=\"177\"")
        .contains("x1=\"40\" y1=\"232\" x2=\"344\" y2=\"232\"")
        .contains("x1=\"40\" y1=\"122\" x2=\"40\" y2=\"232\"")
        .contains("x1=\"116\" y1=\"122\" x2=\"116\" y2=\"232\"")
        .contains("x1=\"192\" y1=\"122\" x2=\"192\" y2=\"232\"")
        .contains("x1=\"268\" y1=\"122\" x2=\"268\" y2=\"232\"")
        .contains("x1=\"344\" y1=\"122\" x2=\"344\" y2=\"232\"")
        // y-axis label baselines (ty+4)
        .contains("x=\"16\" y=\"236\"")
        .contains("x=\"16\" y=\"181\"")
        .contains("x=\"16\" y=\"126\"");
  }

  @Test
  void statisticsCardColumnAndSparkGeometryAreExact() {
    List<ChartPoint> spark =
        List.of(
            new ChartPoint(LocalDate.of(2024, 1, 1), 1),
            new ChartPoint(LocalDate.of(2024, 1, 2), 5));
    String svg =
        cards.render(
            new StatisticsCardModel(
                BadgeType.REPOSITORY,
                BadgeTheme.LIGHT,
                "Repository statistics",
                "demo",
                "30d",
                true,
                true,
                true,
                "acme",
                "Dec 1, 2026",
                "http://localhost:8082/acme/demo",
                List.of(
                    MetricLine.withSparkline(
                        BadgeMetric.STARS, 10L, 2L, 12.4d, true, "30d", spark))));

    // hasRepo → headerDividerY=72, tableTop=102, height=180
    // totalRight=220, changeRight=278, sparkRight=344, metricLabelX=38
    assertThat(svg)
        .contains("height=\"180\"")
        .contains("y1=\"72\"")
        .contains("<text x=\"16\" y=\"92\"")
        .contains("<text x=\"220\" y=\"92\" text-anchor=\"end\"")
        .contains("<text x=\"278\" y=\"92\" text-anchor=\"end\"")
        .contains("<text x=\"344\" y=\"92\" text-anchor=\"end\"")
        .contains(">Trend</text>")
        .contains("<text x=\"38\" y=\"126\"")
        .contains("<text x=\"220\" y=\"126\" text-anchor=\"end\"")
        .contains("<text x=\"278\" y=\"126\" text-anchor=\"end\"")
        .contains("translate(288.0,112.0)")
        .contains("y1=\"150\"")
        .contains("y=\"168\"")
        .contains(">acme</text>")
        .contains(">Last 30 days · Dec 1, 2026</text>")
        .doesNotContain("acme · Last 30 days")
        .contains("vs prev. 30d")
        .contains(">+12.4%</text>")
        .contains("fill=\"#1a7f37\"")
        .contains("href=\"http://localhost:8082/acme/demo\"");

    String noMiniChange =
        cards.render(
            new StatisticsCardModel(
                BadgeType.PROFILE,
                BadgeTheme.LIGHT,
                "Profile statistics",
                "",
                "7d",
                true,
                false,
                true,
                "solo",
                "Dec 2, 2026",
                "http://localhost:8082/solo",
                List.of(MetricLine.of(BadgeMetric.STARS, 4L, -1L, -4.2d, true, "7d"))));
    // no repo → headerDividerY=54, tableTop=84, height=162
    // no mini → changeRight=344, totalRight=286
    assertThat(noMiniChange)
        .contains("height=\"162\"")
        .contains("y1=\"54\"")
        .contains("<text x=\"286\" y=\"74\" text-anchor=\"end\"")
        .contains("<text x=\"344\" y=\"74\" text-anchor=\"end\"")
        .contains(">-4.2%</text>")
        .contains("fill=\"#cf222e\"")
        .doesNotContain(">Trend</text>");
  }

  @Test
  void factoryPortfolioLabelsTitlesAndStarsPortfolioTotalAreExact() {
    assertThat(BadgeRenderModelFactory.portfolioRangeLabel(Period.D30, List.of())).isEmpty();
    assertThat(BadgeRenderModelFactory.portfolioRangeLabel(Period.ALL, List.of())).isEmpty();
    assertThat(BadgeRenderModelFactory.portfolioRangeLabel(Period.ALL, null)).isEmpty();
    assertThat(
            BadgeRenderModelFactory.portfolioRangeLabel(
                Period.ALL,
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 5), 1),
                    new ChartPoint(LocalDate.of(2024, 1, 20), 2))))
        .isEqualTo("Jan 2024");
    assertThat(
            BadgeRenderModelFactory.portfolioRangeLabel(
                Period.Y1,
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 5), 1),
                    new ChartPoint(LocalDate.of(2024, 3, 20), 2))))
        .isEqualTo("Jan 2024 – Mar 2024");

    assertThat(BadgeRenderModelFactory.portfolioYLabels(null, true)).isEmpty();
    assertThat(BadgeRenderModelFactory.portfolioYLabels(List.of(), false)).isEmpty();
    assertThat(
            BadgeRenderModelFactory.portfolioYLabels(
                List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 5)), false))
        .containsExactly("0", "2", "5");
    assertThat(
            BadgeRenderModelFactory.portfolioYLabels(
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 1), 2),
                    new ChartPoint(LocalDate.of(2024, 1, 2), 10)),
                false))
        .containsExactly("0", "5", "10");
    assertThat(
            BadgeRenderModelFactory.portfolioYLabels(
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 1), -8),
                    new ChartPoint(LocalDate.of(2024, 1, 2), -2)),
                true))
        .containsExactly("-8", "-4", "0");
    assertThat(
            BadgeRenderModelFactory.portfolioYLabels(
                List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 0)), true))
        .containsExactly("0", "1");
    assertThat(
            BadgeRenderModelFactory.portfolioYLabels(
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 1), 1000),
                    new ChartPoint(LocalDate.of(2024, 1, 2), 1500)),
                false))
        .containsExactly("0", "750", "1.5k");
    assertThat(
            BadgeRenderModelFactory.portfolioYLabels(
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 1), 2000),
                    new ChartPoint(LocalDate.of(2024, 1, 2), 4000)),
                false))
        .containsExactly("0", "2k", "4k");

    List<ChartPoint> five =
        IntStream.range(0, 5)
            .mapToObj(i -> new ChartPoint(LocalDate.of(2024, 2, 1).plusDays(i), (long) i))
            .toList();
    assertThat(
            BadgeRenderModelFactory.portfolioXLabels(
                Period.D7, PortfolioGrowthGrouping.DAILY, five))
        .containsExactly("Feb 1", "", "Feb 3", "", "Feb 5");
    assertThat(
            BadgeRenderModelFactory.portfolioXLabels(
                Period.D7, PortfolioGrowthGrouping.DAILY, List.of(five.getFirst())))
        .containsExactly("Feb 1");
    assertThat(
            BadgeRenderModelFactory.portfolioXLabels(
                Period.D90, PortfolioGrowthGrouping.WEEKLY, List.of()))
        .isEmpty();

    assertThat(
            BadgeRenderModelFactory.portfolioTitle(
                BadgeMetric.VIEWS, PortfolioGrowthConfig.Mode.TOTAL_STARS))
        .isEqualTo("Portfolio views growth");
    assertThat(
            BadgeRenderModelFactory.portfolioTitle(
                BadgeMetric.FORKS, PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY))
        .isEqualTo("Portfolio forks gained");
    assertThat(
            BadgeRenderModelFactory.portfolioTitle(
                BadgeMetric.STARS, PortfolioGrowthConfig.Mode.TOTAL_STARS))
        .isEqualTo("Portfolio star growth");

    TopRepositoriesModel starsTotal =
        (TopRepositoriesModel)
            factory.from(
                new BadgeMetricsSnapshot(
                    BadgeType.TOP_REPOSITORIES,
                    BadgeTheme.LIGHT,
                    Period.D30,
                    "owner",
                    null,
                    new TopRepositoriesConfig(
                        3,
                        TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                        BadgeMetric.STARS,
                        List.of(),
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        true),
                    Map.of(),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(
                        new TopRepoItem(
                            1L, "a", "d", "Java", "#b07219", 10, 1, 10L, "Stars", List.of()),
                        new TopRepoItem(
                            2L, "b", "d", "Go", "#00add8", 5, 0, 5L, "Stars", List.of())),
                    2,
                    0L,
                    true));
    assertThat(starsTotal.portfolioTotal()).isEqualTo(15L);

    TopRepositoriesModel zeroStars =
        (TopRepositoriesModel)
            factory.from(
                new BadgeMetricsSnapshot(
                    BadgeType.TOP_REPOSITORIES,
                    BadgeTheme.LIGHT,
                    Period.D30,
                    "owner",
                    null,
                    new TopRepositoriesConfig(
                        3,
                        TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                        BadgeMetric.STARS,
                        List.of(),
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        true),
                    Map.of(),
                    Map.of(),
                    List.of(),
                    null,
                    null,
                    List.of(
                        new TopRepoItem(
                            1L, "a", "d", "Java", "#b07219", 0, 0, 0L, "Stars", List.of())),
                    1,
                    0L,
                    true));
    assertThat(zeroStars.portfolioTotal()).isNull();
  }

  @Test
  void topHtmlToggleBranchesAndUnsupportedDelegatesAreStrict() {
    TopRepoItem described =
        new TopRepoItem(
            1L, "alpha", "First repo", "Java", "#b07219", 10, 2, 10L, "Stars", List.of());
    String shown =
        topHtml.renderFragment(
            BadgeTestSupport.topModel(
                BadgeTheme.LIGHT,
                "Top repositories",
                "30d",
                "northstar",
                true,
                true,
                true,
                List.of(described)));
    assertThat(shown)
        .contains("class=\"rgm-top__desc\">First repo</p>")
        .contains("class=\"rgm-top__lang\"")
        .contains(">Java</span>")
        .doesNotContain("class=\"rgm-top__spark\"");

    String hidden =
        topHtml.renderFragment(
            BadgeTestSupport.topModel(
                BadgeTheme.LIGHT,
                "Top repositories",
                "30d",
                "northstar",
                false,
                false,
                false,
                List.of(described)));
    assertThat(hidden)
        .doesNotContain("class=\"rgm-top__desc\"")
        .doesNotContain("First repo")
        .doesNotContain("class=\"rgm-top__lang\"")
        .doesNotContain(">Java</span>")
        .doesNotContain("class=\"rgm-top__spark\"");

    ViewCounterModel counter = new ViewCounterModel(BadgeTheme.LIGHT, "Views", 1);
    assertThatThrownBy(() -> profile.render(counter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unsupported profile");
    assertThatThrownBy(() -> repository.render(counter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unsupported repository");

    assertThatThrownBy(
            () -> new SvgBadgeRendererRegistry(List.of()).render(BadgeType.PROFILE, counter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("No SVG renderer");
  }

  private static EmbedCodeExporter testEmbeds() {
    return new EmbedCodeExporter(
        new AppSettings("UTC", "http://localhost:8082", null),
        new BadgesSettings(null, 100, java.time.Duration.ofMinutes(1), 1000, 30));
  }
}
