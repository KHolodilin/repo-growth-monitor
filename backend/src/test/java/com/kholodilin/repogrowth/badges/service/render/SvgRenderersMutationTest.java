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
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Exact SVG geometry / theme assertions that kill STRONGER math and conditional mutants in
 * badges.service.render.
 */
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
    assertThat(BadgeThemeColors.of(BadgeTheme.DARK).background()).isEqualTo("#0d1117");
    assertThat(BadgeThemeColors.of(BadgeTheme.DARK).accent()).isEqualTo("#58a6ff");
    assertThat(BadgeThemeColors.of(null).background()).isEqualTo("#ffffff");
    assertThat(BadgeThemeColors.of(BadgeTheme.AUTO).background()).isEqualTo("#ffffff");
  }

  @Test
  void metricIconPathsAreNonEmptyForEveryMetric() {
    for (BadgeMetric metric : BadgeMetric.values()) {
      assertThat(MetricIconPaths.path(metric)).isNotBlank();
      assertThat(MetricIconPaths.icon(metric, "#0969da", 20, 6))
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
                BadgeType.REPOSITORY, BadgeTheme.LIGHT, "7d", List.of(stars, viewsMissing)));
    assertThat(svg)
        .contains(">|</text>")
        .contains("Stars · 7d 3")
        .contains("Views —")
        .contains("fill=\"#ffffff\"")
        .contains("height=\"32\"");
    // width = max(120, x+10) after two metrics; must stay positive and include viewBox match
    assertThat(svg).containsPattern("width=\"(\\d+)\"");
    int width = Integer.parseInt(svg.replaceAll("(?s).*?width=\"(\\d+)\".*", "$1"));
    assertThat(width).isGreaterThanOrEqualTo(120);
    assertThat(svg).contains("viewBox=\"0 0 " + width + " 32\"");
  }

  @Test
  void statisticsCardHeightChangeSparklineAndPeriod() {
    List<ChartPoint> spark =
        List.of(
            new ChartPoint(LocalDate.of(2024, 1, 1), 1),
            new ChartPoint(LocalDate.of(2024, 1, 2), 5));
    String svg =
        cards.render(
            new StatisticsCardModel(
                BadgeType.PROFILE,
                BadgeTheme.DARK,
                "owner",
                "Profile",
                "30d",
                true,
                true,
                List.of(
                    MetricLine.withSparkline(BadgeMetric.STARS, 10L, 2L, true, "30d", spark),
                    MetricLine.of(BadgeMetric.FORKS, null, null, false, "30d"))));
    assertThat(svg)
        .contains("width=\"520\"")
        .contains("height=\"160\"") // 72 + 2*44
        .contains("viewBox=\"0 0 520 160\"")
        .contains("Profile · 30d")
        .contains("Stars · 30d")
        .contains(">10</text>")
        .contains(">+2</text>")
        .contains(">—")
        .contains("translate(400,66)") // y starts 70; first sparkline y-4=66
        .contains("fill=\"#0d1117\"");
  }

  @Test
  void statisticsCardOmitsChangeAndSparklineWhenDisabled() {
    String svg =
        cards.render(
            new StatisticsCardModel(
                BadgeType.REPOSITORY,
                BadgeTheme.LIGHT,
                "owner/demo",
                "Repository",
                null,
                false,
                false,
                List.of(MetricLine.of(BadgeMetric.STARS, 4L, 9L, false, "30d"))));
    assertThat(svg)
        .contains("height=\"116\"") // 72 + 44
        .contains(">Repository</text>")
        .doesNotContain("+9")
        .doesNotContain("translate(400,")
        .doesNotContain("stroke-width=\"1.5\"");
  }

  @Test
  void portfolioGrowthExactFrameMissingTotalsAndLabels() {
    String empty =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Portfolio star growth",
                "30d",
                null,
                null,
                PortfolioGrowthConfig.Mode.TOTAL_STARS,
                List.of(),
                List.of("ignored")));
    assertThat(empty)
        .contains("width=\"720\"")
        .contains("height=\"220\"")
        .contains("total —")
        .contains("gained —")
        .doesNotContain("1 Jan");

    String labeled =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.DARK,
                "Portfolio stars gained",
                "all",
                100L,
                5L,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                List.of(
                    new ChartPoint(LocalDate.of(2024, 1, 1), 10),
                    new ChartPoint(LocalDate.of(2024, 1, 2), 20)),
                List.of("1 Jan", "2 Jan")));
    assertThat(labeled)
        .contains("total 100")
        .contains("gained +5")
        .contains("x=\"30.0\"")
        .contains("x=\"690.0\"") // 30 + 660
        .contains(">1 Jan</text>")
        .contains(">2 Jan</text>")
        .contains("fill=\"#0d1117\"");

    String blankLabelSkipped =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Portfolio star growth",
                "7d",
                1L,
                0L,
                PortfolioGrowthConfig.Mode.TOTAL_STARS,
                List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 1)),
                List.of("  ")));
    assertThat(blankLabelSkipped).doesNotContain("y=\"200\"");
  }

  @Test
  void topRepositoriesGeometryDescriptionLanguageAndSparklines() {
    String longDesc = "x".repeat(80);
    List<ChartPoint> spark =
        List.of(
            new ChartPoint(LocalDate.of(2024, 1, 1), 1),
            new ChartPoint(LocalDate.of(2024, 1, 2), 4));
    String two =
        top.render(
            new TopRepositoriesModel(
                BadgeTheme.LIGHT,
                "Top repositories",
                "30d",
                "acme",
                true,
                true,
                true,
                List.of(
                    new TopRepoItem(
                        1L, "one", longDesc, "Java", "#b07219", 10, 2, 10L, "Stars", spark),
                    new TopRepoItem(
                        2L, "two", "short", "Go", "#00add8", 5, 0, null, "Stars", List.of()))));
    assertThat(two)
        .contains("width=\"696\"") // 2*340 + 16 gap
        .contains("height=\"172\"") // 36 + 1*(16+72+32+16)
        .contains("Top repositories (30d)")
        .contains("rx=\"6\"")
        .contains("fill=\"#0969da\"")
        .contains("x".repeat(48))
        .contains("x".repeat(32))
        .doesNotContain(longDesc)
        .contains("circle cx=\"21\"") // cardPad 16 + 5
        .contains(">Java</text>")
        .contains("★ 10")
        .doesNotContain("Stars 10")
        .contains("transform=\"translate(234,") // cardX + cardW - pad - 90
        .contains(">two</text>")
        .contains("★ 5")
        .contains("href=\"https://github.com/acme/one\"")
        .contains("xlink:href=\"https://github.com/acme/two\"")
        .doesNotContain("width=\"100%\"");

    String threeNoExtras =
        top.render(
            new TopRepositoriesModel(
                BadgeTheme.DARK,
                "Top repositories",
                "7d",
                "acme",
                false,
                false,
                false,
                List.of(item("a", null, null), item("b", "  ", ""), item("c", "ok", "Rust"))));
    assertThat(threeNoExtras)
        .contains("width=\"696\"")
        .contains("height=\"224\"") // 36 + 2*86 + 16 gap
        .contains("Top repositories (7d)")
        .contains("rx=\"6\"")
        .contains("fill=\"#58a6ff\"")
        .doesNotContain("<circle")
        .doesNotContain("stroke-width=\"1.5\"")
        .doesNotContain(">ok</text>")
        .doesNotContain(">Rust</text>")
        .doesNotContain("width=\"100%\"");
  }

  @Test
  void viewCounterWidthUsesLabelAndValueLengths() {
    String shortSvg = views.render(new ViewCounterModel(BadgeTheme.LIGHT, "Views", 9));
    assertThat(shortSvg)
        .contains("width=\"140\"")
        .contains("height=\"28\"")
        .contains("x=\"128\"") // width - 12
        .contains(">9</text>");

    String longSvg =
        views.render(new ViewCounterModel(BadgeTheme.DARK, "Profile views counter", 12345));
    int width = Integer.parseInt(longSvg.replaceAll("(?s).*?width=\"(\\d+)\".*", "$1"));
    assertThat(width).isEqualTo(40 + "Profile views counter".length() * 7 + "12,345".length() * 8);
    assertThat(longSvg).contains("x=\"" + (width - 12) + "\"");
  }

  @Test
  void profileAndRepositoryDelegateOnlyMatchingModels() {
    CompactBadgeModel compactModel =
        new CompactBadgeModel(
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            "30d",
            List.of(MetricLine.of(BadgeMetric.STARS, 1L, null, false, "30d")));
    StatisticsCardModel cardModel =
        new StatisticsCardModel(
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            "owner",
            "Profile",
            "30d",
            false,
            false,
            List.of(MetricLine.of(BadgeMetric.STARS, 2L, null, false, "30d")));
    assertThat(profile.render(compactModel)).contains("height=\"32\"");
    assertThat(profile.render(cardModel)).contains("width=\"520\"");
    assertThat(repository.render(compactModel)).contains("height=\"32\"");
    assertThat(repository.render(cardModel)).contains("width=\"520\"");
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
                "owner",
                "Profile",
                "30d",
                true,
                false,
                lines));
    int expectedHeight = 72 + lines.size() * 44;
    assertThat(svg).contains("height=\"" + expectedHeight + "\"");
    for (BadgeMetric metric : BadgeMetric.values()) {
      assertThat(svg).contains(MetricIconPaths.path(metric));
    }
  }

  private static TopRepoItem item(String name, String desc, String language) {
    return new TopRepoItem(1L, name, desc, language, "#abc", 1, 0, 1L, "Stars", List.of());
  }
}
