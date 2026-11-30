package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import java.util.List;
import org.junit.jupiter.api.Test;

class TopRepositoriesSvgRendererMutationTest {
  private final TopRepositoriesSvgRenderer renderer = new TopRepositoriesSvgRenderer();

  @Test
  void lightAutomaticLayoutUsesExactHeightsBarsAndTrackColor() {
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                "Top repositories",
                "Last 30 days",
                true,
                true,
                true,
                false,
                "Stars",
                100L,
                3,
                List.of(
                    item("alpha", 10, 100L, "Stars"),
                    item("beta", 5, 50L, "Stars"),
                    item("gamma", 25, null, "Stars"))));

    assertThat(svg)
        .contains("width=\"360\"")
        .contains("height=\"348\"")
        .contains("viewBox=\"0 0 360 348\"")
        .contains("width=\"359\" height=\"348\"")
        .contains("rx=\"11\"")
        .contains(">Top repositories</text>")
        .contains("y=\"34\"")
        .contains(">acme · Last 30 days</text>")
        .contains("y=\"58\"")
        .contains("font-size=\"30\"")
        .contains(">100</text>")
        .contains("y=\"106\"")
        .contains(">Stars</text>")
        .contains("y=\"126\"")
        .contains(">Across 3 repositories</text>")
        .contains("y=\"142\"")
        .contains("x1=\"16\" y1=\"158\" x2=\"344\" y2=\"158\"")
        .contains(">Top 3 by stars</text>")
        .contains("y=\"174\"")
        .contains(">1</text>")
        .contains(">2</text>")
        .contains(">3</text>")
        .contains("href=\"https://github.com/acme/alpha\"")
        .contains("x=\"38\"")
        .contains("y=\"210\"")
        .contains("fill=\"#eaeef2\"")
        .contains("width=\"300\" height=\"6\" rx=\"3\" fill=\"#eaeef2\"")
        .contains("width=\"300\" height=\"6\" rx=\"3\" fill=\"#3fb950\"")
        .contains("width=\"150\" height=\"6\" rx=\"3\" fill=\"#3fb950\"")
        .contains("width=\"75\" height=\"6\" rx=\"3\" fill=\"#3fb950\"")
        .contains("y=\"224\"")
        .contains("y=\"268\"")
        .contains("y=\"312\"")
        .contains(">—</text>")
        .contains(">30 Nov 2026</text>")
        .contains("y=\"336\"")
        .contains(">Repo Growth Monitor</text>")
        .contains("text-anchor=\"end\"")
        .contains("x=\"344\"");
  }

  @Test
  void darkManualBarsUseDarkTrackAndDashOrZeroValues() {
    String svg =
        renderer.render(
            model(
                BadgeTheme.DARK,
                "Selected repositories",
                "",
                false,
                false,
                true,
                true,
                "Forks",
                null,
                2,
                List.of(
                    item("one", 9, null, ""),
                    item("two", 3, 0L, "Forks"))));

    assertThat(svg)
        .contains("fill=\"#0d1117\"")
        .contains(">Selected repositories</text>")
        .doesNotContain("Top 2 by")
        .doesNotContain("Across ")
        .contains("fill=\"#21262d\"")
        .doesNotContain("fill=\"#eaeef2\"")
        .contains("width=\"300\" height=\"6\" rx=\"3\" fill=\"#21262d\"")
        .contains(">—</text>")
        .contains(">0</text>")
        .contains("href=\"https://github.com/acme/one\"")
        .contains("fill=\"#58a6ff\"");
  }

  @Test
  void wrappedTitleAndNameAffectHeightAndBarPlacement() {
    String longTitle = "Top repositories by unique cloners across the whole portfolio";
    String longName = "super-long-repository-name-that-wraps-onto-two-lines";
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                longTitle,
                "Last 7 days",
                true,
                true,
                true,
                false,
                "Unique cloners",
                40L,
                1,
                List.of(item(longName, 1, 40L, "Unique cloners"))));

    assertThat(svg)
        .contains("height=\"296\"")
        .contains(">Top repositories by unique cloners</text>")
        .contains(">across the whole portfolio</text>")
        .contains("y=\"54\"")
        .contains("y=\"78\"")
        .contains(">super-long-repository-name-that-</text>")
        .contains(">wraps-onto-two-lines</text>")
        .contains("y=\"230\"")
        .contains("y=\"246\"")
        .contains("y=\"260\"")
        .contains("width=\"300\" height=\"6\" rx=\"3\" fill=\"#3fb950\"")
        .contains("y=\"284\"");
  }

  @Test
  void zeroMaxValueSkipsGreenBarButKeepsTrack() {
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                "Top repositories",
                "",
                false,
                false,
                true,
                false,
                "Stars",
                null,
                1,
                List.of(item("zero", 0, 0L, "Stars"))));
    assertThat(svg)
        .contains("fill=\"#eaeef2\"")
        .contains("width=\"300\" height=\"6\" rx=\"3\" fill=\"#eaeef2\"")
        .doesNotContain("height=\"6\" rx=\"3\" fill=\"#3fb950\"")
        .contains(">0</text>");
  }

  private static TopRepositoriesModel model(
      BadgeTheme theme,
      String title,
      String periodLabel,
      boolean showOwner,
      boolean showPortfolioTotal,
      boolean showComparisonBars,
      boolean manual,
      String rankingLabel,
      Long portfolioTotal,
      int scopeCount,
      List<TopRepoItem> items) {
    return new TopRepositoriesModel(
        theme,
        title,
        "30d",
        periodLabel,
        "acme",
        showOwner,
        showPortfolioTotal,
        showComparisonBars,
        manual,
        rankingLabel,
        portfolioTotal,
        scopeCount,
        "30 Nov 2026",
        false,
        false,
        false,
        items);
  }

  private static TopRepoItem item(String name, long stars, Long selected, String label) {
    return new TopRepoItem(1L, name, "", "Java", "#b07219", stars, 0, selected, label, List.of());
  }
}
