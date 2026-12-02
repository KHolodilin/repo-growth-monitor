package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Mutation-focused assertions for portfolio SVG layout and summary branches. */
class PortfolioGrowthSvgRendererMutationTest {
  private final PortfolioGrowthSvgRenderer portfolio = new PortfolioGrowthSvgRenderer();

  @Test
  void rejectsNonPortfolioModels() {
    assertThatThrownBy(() ->
            portfolio.render(
                new CompactBadgeModel(
                    BadgeType.PROFILE, BadgeTheme.LIGHT, "30d", false, "o", List.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("PortfolioGrowthModel");
  }

  @Test
  void gainsLayoutUsesExactHeightsDividersAndBarGeometry() {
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

    // titleY=26, meta=44, summary=66, divider=94, caption=108, chartTop=122,
    // after chart+18 -> 250, footer band +28 -> height 278, footerY 268
    assertThat(svg)
        .contains("height=\"278\"")
        .contains("viewBox=\"0 0 360 278\"")
        .contains("y=\"26\"")
        .contains("y=\"44\"")
        .contains("y=\"66\"")
        .contains("y1=\"94\"")
        .contains("y=\"108\"")
        .contains(">Daily change.</text>")
        .contains("y1=\"250\"")
        .contains("y=\"268\"")
        .contains(">+7</text>")
        .contains("fill=\"#1a7f37\"")
        .contains(">acme</text>")
        .contains(">Last 7 days · Dec 1, 2026</text>")
        .doesNotContain("Nov 2026")
        // slot=152, barW=10, x0=111.00, x1=263.00; h for 1=55, for 2=110; top0=177, top1=122
        .contains(
            "<rect x=\"111.00\" y=\"177.00\" width=\"10.00\" height=\"55.00\" fill=\"#1a7f37\"/>")
        .contains(
            "<rect x=\"263.00\" y=\"122.00\" width=\"10.00\" height=\"110.00\" fill=\"#1a7f37\"/>")
        .contains("text-anchor=\"start\"")
        .contains("text-anchor=\"end\"")
        .contains(">1</text>")
        .contains(">2</text>")
        .contains(">0</text>");
  }

  @Test
  void totalModeOmitsPlotCaptionAndUsesStepPathWithExactHeight() {
    String svg =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.DARK,
                "Portfolio star growth",
                "30d",
                "Last 30 days",
                "Jan–Mar",
                "solo",
                true,
                "http://localhost:8082/solo",
                "Mar 3",
                9L,
                -4L,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.TOTAL_STARS,
                PortfolioGrowthGrouping.DAILY,
                "",
                List.of(
                    new ChartPoint(LocalDate.of(2024, 3, 1), 5),
                    new ChartPoint(LocalDate.of(2024, 3, 2), 9)),
                List.of("1 Mar", "2 Mar"),
                List.of()));

    // no plot caption: chartTop=108, secondDivider=236, height=264, footerY=254
    assertThat(svg)
        .contains("height=\"264\"")
        .contains("viewBox=\"0 0 360 264\"")
        .contains("y1=\"94\"")
        .contains("y1=\"236\"")
        .contains("y=\"254\"")
        .contains(">9</text>")
        .contains(">-4</text>")
        .contains("fill=\"#f85149\"")
        .contains(">net change</text>")
        .contains(">solo</text>")
        .contains(">Last 30 days · Mar 3</text>")
        .doesNotContain(">Jan–Mar</text>")
        .contains("stroke=\"#3fb950\"")
        .contains("stroke-width=\"2\"")
        .contains("translate(40,108)")
        .contains("<path d=\"")
        .doesNotContain("width=\"10.00\"");
  }

  @Test
  void emptyHistorySignedNullTotalsAndBlankOwnerBranches() {
    String empty =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Portfolio star growth",
                "30d",
                "Last 30 days",
                "",
                "   ",
                true,
                "http://localhost:8082/o",
                null,
                null,
                null,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.TOTAL_STARS,
                PortfolioGrowthGrouping.DAILY,
                null,
                List.of(),
                List.of("ignored"),
                List.of("8", "", "0")));
    assertThat(empty)
        .contains("No history yet")
        .contains(">—</text>")
        .contains(">Last 30 days</text>")
        .doesNotContain(">   </text>")
        .contains(">8</text>")
        .contains(">0</text>")
        .doesNotContain("Dec ");

    String zeroGain =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Daily star gains",
                "7d",
                "",
                "range",
                null,
                true,
                "http://localhost:8082/o",
                " ",
                12L,
                0L,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                PortfolioGrowthGrouping.DAILY,
                "Daily change.",
                List.of(
                    new ChartPoint(LocalDate.of(2024, 4, 1), -2),
                    new ChartPoint(LocalDate.of(2024, 4, 2), 0),
                    new ChartPoint(LocalDate.of(2024, 4, 3), 3)),
                List.of("1 Apr", "", "3 Apr"),
                List.of()));
    // no owner → collapsed header; chartTop=110 with plot caption
    assertThat(zeroGain)
        .contains(">0</text>")
        .contains("fill=\"#cf222e\"")
        .contains("fill=\"#1a7f37\"")
        .doesNotContain(">range</text>")
        .contains(">1 Apr</text>")
        .contains(">3 Apr</text>")
        .contains(
            "<rect x=\"85.67\" y=\"176.00\" width=\"10.00\" height=\"44.00\" fill=\"#cf222e\"/>")
        .contains(
            "<rect x=\"288.33\" y=\"110.00\" width=\"10.00\" height=\"66.00\" fill=\"#1a7f37\"/>")
        .doesNotContain("> </text>");
  }

  @Test
  void singlePointAxesAndAllNegativeBarsClampMaxToZero() {
    String single =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Daily star gains",
                "7d",
                "Last 7 days",
                "",
                "o",
                false,
                "http://localhost:8082/o",
                "d",
                1L,
                1L,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                PortfolioGrowthGrouping.DAILY,
                "",
                List.of(new ChartPoint(LocalDate.of(2024, 6, 1), 1)),
                List.of("1 Jun"),
                List.of("1")));
    // no owner / no caption → summaryY=54, chartTop=96, height=252, footerY=242
    assertThat(single)
        .contains("height=\"252\"")
        .contains("y=\"155\"")
        .contains(">1 Jun</text>")
        .contains("text-anchor=\"start\"")
        .contains(
            "<rect x=\"187.00\" y=\"96.00\" width=\"10.00\" height=\"110.00\" fill=\"#1a7f37\"/>");

    String allNeg =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.DARK,
                "Daily star gains",
                "7d",
                "Last 7 days",
                "",
                "o",
                false,
                "http://localhost:8082/o",
                "d",
                null,
                -3L,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                PortfolioGrowthGrouping.DAILY,
                "Daily change.",
                List.of(
                    new ChartPoint(LocalDate.of(2024, 7, 1), -3),
                    new ChartPoint(LocalDate.of(2024, 7, 2), -1)),
                List.of("1 Jul", "2 Jul"),
                List.of("0", "-1", "-3")));
    // no owner + caption → chartTop=110
    assertThat(allNeg)
        .contains(">-3</text>")
        .contains("fill=\"#f85149\"")
        .contains(">—</text>")
        .contains(
            "<rect x=\"111.00\" y=\"110.00\" width=\"10.00\" height=\"110.00\" fill=\"#f85149\"/>")
        .contains(
            "<rect x=\"263.00\" y=\"110.00\" width=\"10.00\" height=\"36.67\" fill=\"#f85149\"/>");

    String middleAnchor =
        portfolio.render(
            new PortfolioGrowthModel(
                BadgeTheme.LIGHT,
                "Daily star gains",
                "7d",
                "Last 7 days",
                "",
                "o",
                false,
                "http://localhost:8082/o",
                "d",
                3L,
                3L,
                BadgeMetric.STARS,
                PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                PortfolioGrowthGrouping.DAILY,
                "Daily change.",
                List.of(
                    new ChartPoint(LocalDate.of(2024, 8, 1), 1),
                    new ChartPoint(LocalDate.of(2024, 8, 2), 1),
                    new ChartPoint(LocalDate.of(2024, 8, 3), 1)),
                List.of("1 Aug", "2 Aug", "3 Aug"),
                List.of()));
    assertThat(middleAnchor)
        .contains("text-anchor=\"middle\"")
        .contains(">2 Aug</text>")
        .contains("x=\"192.0\"");
  }
}
