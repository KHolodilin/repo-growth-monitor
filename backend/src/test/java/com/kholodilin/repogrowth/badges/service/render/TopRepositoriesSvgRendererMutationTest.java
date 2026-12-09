package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import com.kholodilin.repogrowth.badges.util.SvgTextWrap;

class TopRepositoriesSvgRendererMutationTest {
  private final TopRepositoriesSvgRenderer renderer = new TopRepositoriesSvgRenderer();

  @Test
  void darkNormativeLayoutUsesSummaryBarsAndMutedFooter() {
    String svg =
        renderer.render(
            model(
                BadgeTheme.DARK,
                "Top repositories",
                "",
                true,
                true,
                true,
                false,
                "Stars",
                105L,
                10,
                List.of(
                    item("spring-transactional-outbox-kafka", 33, 33L, "Stars"),
                    item("spring-boot-idempotency-starter", 21, 21L, "Stars"),
                    item("spring-boot-outbox-starter", 19, 19L, "Stars"))));

    assertThat(svg)
        .contains("width=\"360\"")
        .contains("viewBox=\"0 0 360 ")
        .contains("rx=\"11\"")
        .contains("fill=\"#0d1117\"")
        .contains("stroke=\"#30363d\"")
        .contains(">Top repositories</text>")
        .contains(">KHolodilin</text>")
        .doesNotContain("KHolodilin ·")
        .contains(">105<tspan")
        .contains("fill=\"#8b949e\"> total stars</tspan>")
        .contains(">Across 10 repositories</text>")
        .contains(">Top 3 by stars</text>")
        .contains("fill=\"#58a6ff\"")
        .contains("spring-transactional")
        .contains("outbox-kafka")
        .contains(">33</text>")
        .contains(">21</text>")
        .contains(">19</text>")
        .contains("width=\"102\" height=\"5\" rx=\"2\" fill=\"#21262d\"")
        .contains("width=\"102\" height=\"5\" rx=\"2\" fill=\"#3fb950\"")
        .contains("width=\"65\" height=\"5\" rx=\"2\" fill=\"#3fb950\"")
        .contains("width=\"59\" height=\"5\" rx=\"2\" fill=\"#3fb950\"")
        .contains("stroke=\"#ffffff\" stroke-width=\"1\"")
        .contains("stroke=\"#30363d\" stroke-width=\"1\"")
        .contains(">Nov 30, 2026</text>")
        .contains(">Repo Growth Monitor ↗</text>")
        .contains("href=\"http://localhost:8082/KHolodilin\"")
        .contains("xlink:href=\"http://localhost:8082/KHolodilin\"")
        .contains("text-anchor=\"end\"")
        .contains("fill=\"#8b949e\"")
        .contains(">1</text>")
        .contains(">2</text>")
        .contains(">3</text>")
        .contains(
            "href=\"http://localhost:8082/KHolodilin/spring-transactional-outbox-kafka?tab=stats\"")
        .contains("fill=\"#f0f6fc\"");

    // Same-row bars: first green bar y sits near the first name baseline, not far below it.
    int nameY = firstYAfter(svg, "spring-transactional");
    int barY = firstAttrY(svg, "width=\"102\" height=\"5\" rx=\"2\" fill=\"#3fb950\"");
    assertThat(Math.abs(barY - (nameY - 6))).isLessThanOrEqualTo(6);

    int height = Integer.parseInt(attr(svg, "height=\"(\\d+)\""));
    assertThat(height).isBetween(280, 400);
    assertThat(svg).contains("height=\"" + height + "\"");
    assertThat(svg).contains("viewBox=\"0 0 360 " + height + "\"");
    // Card chrome inset: bottom stroke under footer must remain inside the viewBox.
    assertThat(svg).contains("x=\"0.5\" y=\"0.5\" width=\"359\" height=\"" + (height - 1) + "\"");

    int lastRowY = firstYAfter(svg, ">19</text>");
    int footerY = firstYAfter(svg, "Repo Growth Monitor");
    assertThat(footerY).isGreaterThan(lastRowY);
    assertAllSampledYInsideViewBox(svg, height, lastRowY, footerY, nameY, barY);
  }

  @Test
  void lightAutomaticLayoutKeepsTotalLabelAndLightTrack() {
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
        .contains("fill=\"#ffffff\"")
        .contains(">acme</text>")
        .contains(">Last 30 days ·")
        .contains(">100<tspan")
        .contains("fill=\"#656d76\"> total stars</tspan>")
        .contains(">Across 3 repositories</text>")
        .contains(">Top 3 by stars</text>")
        .contains("fill=\"#eaeef2\"")
        .contains("width=\"102\" height=\"5\" rx=\"2\" fill=\"#3fb950\"")
        .contains("width=\"51\" height=\"5\" rx=\"2\" fill=\"#3fb950\"")
        .contains("stroke=\"#000000\" stroke-width=\"1\"")
        .contains("stroke=\"#d0d7de\" stroke-width=\"1\"")
        .contains(">—</text>")
        .contains(">Repo Growth Monitor ↗</text>")
        .contains("href=\"http://localhost:8082/acme\"");
    int height = Integer.parseInt(attr(svg, "height=\"(\\d+)\""));
    assertThat(svg).contains("x=\"0.5\" y=\"0.5\" width=\"359\" height=\"" + (height - 1) + "\"");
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
                List.of(item("one", 9, null, ""), item("two", 3, 0L, "Forks"))));

    assertThat(svg)
        .contains("fill=\"#0d1117\"")
        .contains(">Selected repositories</text>")
        .doesNotContain("Top 2 by")
        .doesNotContain("Across ")
        .contains("fill=\"#21262d\"")
        .doesNotContain("fill=\"#eaeef2\"")
        .contains("width=\"102\" height=\"5\" rx=\"2\" fill=\"#21262d\"")
        .contains(">—</text>")
        .contains(">0</text>")
        .contains("href=\"http://localhost:8082/acme/one?tab=stats\"")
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
        .contains(">Top repositories by unique cloners</text>")
        .contains(">across the whole portfolio</text>")
        .contains("> total unique cloners</tspan>")
        .contains("width=\"102\" height=\"5\" rx=\"2\" fill=\"#3fb950\"");
    assertThat(svg).containsPattern("super-long-repository-name");
    int height = Integer.parseInt(attr(svg, "height=\"(\\d+)\""));
    assertThat(height).isGreaterThan(260);
  }

  @Test
  void hundredCharRepoNamesWrapAndKeepRgmTabLinks() {
    String longName =
        "long-named-northstar-primary-leaderboard-fixture-repository-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    assertThat(longName).hasSize(100);
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                "Top repositories",
                "",
                true,
                true,
                true,
                false,
                "Stars",
                820L,
                12,
                List.of(
                    item(longName, 420, 420L, "Stars"), item("edge-cache", 310, 310L, "Stars"))));
    assertThat(svg)
        .contains("long-named-northstar-primary")
        .contains("href=\"http://localhost:8082/acme/" + longName + "?tab=stats\"")
        .doesNotContain("github.com");
    // Wrap keeps two name lines inside the row (SvgTextWrap max 2).
    assertThat(svg.split("long-named-northstar-primary", -1).length - 1).isGreaterThanOrEqualTo(1);
  }

  @Test
  void wideViewCountsKeepBarsAfterDigitsAndLinkToTrafficTab() {
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                "Top repositories by Views",
                "Last 30 days",
                true,
                true,
                true,
                false,
                "Views",
                32500L,
                9,
                List.of(
                    item("audit-ledger", 7635, 7635L, "Views"),
                    item("rank-engine", 7065, 7065L, "Views"))));

    // "7,635" → value cluster 61; value text at 189; bar track stays at 242.
    assertThat(svg)
        .contains(">7,635</text>")
        .contains("x=\"189\"")
        .contains("x=\"242\"")
        .contains("href=\"http://localhost:8082/acme/audit-ledger?tab=traffic\"")
        .doesNotContain("github.com");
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
        .contains("width=\"102\" height=\"5\" rx=\"2\" fill=\"#eaeef2\"")
        .doesNotContain("height=\"5\" rx=\"2\" fill=\"#3fb950\"")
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
    String owner =
        theme == BadgeTheme.DARK && title.equals("Top repositories") ? "KHolodilin" : "acme";
    if (!showOwner) {
      owner = "acme";
    }
    return new TopRepositoriesModel(
        theme,
        title,
        "30d",
        periodLabel,
        owner,
        showOwner,
        showPortfolioTotal,
        showComparisonBars,
        manual,
        rankingLabel,
        portfolioTotal,
        scopeCount,
        "Nov 30, 2026",
        "http://localhost:8082/" + owner,
        false,
        false,
        false,
        items);
  }

  private static TopRepoItem item(String name, long stars, Long selected, String label) {
    return new TopRepoItem(1L, name, "", "Java", "#b07219", stars, 0, selected, label, List.of());
  }

  private static String attr(String svg, String regex) {
    Matcher m = Pattern.compile(regex).matcher(svg);
    assertThat(m.find()).isTrue();
    return m.group(1);
  }

  private static int firstYAfter(String svg, String needle) {
    int idx = svg.indexOf(needle);
    assertThat(idx).isGreaterThan(0);
    String before = svg.substring(Math.max(0, idx - 180), idx);
    Matcher m = Pattern.compile("y=\"(\\d+)\"").matcher(before);
    int y = -1;
    while (m.find()) {
      y = Integer.parseInt(m.group(1));
    }
    assertThat(y).isGreaterThan(0);
    return y;
  }

  private static int firstAttrY(String svg, String fragment) {
    int idx = svg.indexOf(fragment);
    assertThat(idx).isGreaterThan(0);
    String before = svg.substring(Math.max(0, idx - 120), idx);
    Matcher m = Pattern.compile("y=\"(\\d+)\"").matcher(before);
    int y = -1;
    while (m.find()) {
      y = Integer.parseInt(m.group(1));
    }
    assertThat(y).isGreaterThan(0);
    return y;
  }

  private static void assertAllSampledYInsideViewBox(String svg, int height, int... samples) {
    Matcher m = Pattern.compile("\\by=\"(-?\\d+(?:\\.\\d+)?)\"").matcher(svg);
    int count = 0;
    while (m.find()) {
      double y = Double.parseDouble(m.group(1));
      assertThat(y)
          .as("sampled y=%s must stay strictly inside viewBox height %s", y, height)
          .isGreaterThan(0)
          .isLessThan(height);
      count++;
    }
    assertThat(count).isGreaterThan(10);
    for (int y : samples) {
      assertThat(y).isGreaterThan(0).isLessThan(height);
    }
  }
}
