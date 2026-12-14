package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.render.LanguageShareItem;
import com.kholodilin.repogrowth.badges.model.render.LanguagesBadgeStatus;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesModel;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.util.LanguageColors;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class MostUsedLanguagesSvgRendererTest {
  private final MostUsedLanguagesSvgRenderer renderer = new MostUsedLanguagesSvgRenderer();

  @Test
  void declaresItsBadgeType() {
    assertThat(renderer.type()).isEqualTo(BadgeType.MOST_USED_LANGUAGES);
  }

  @Test
  void rendersCompositeBarLegendFooterAndAccessibleTitle() {
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                items("TypeScript", 4500, "Java", 2000, "Python", 1200),
                other(2300),
                LanguagesBadgeStatus.COMPLETE,
                false));

    assertThat(svg)
        .startsWith("<svg ")
        .contains("width=\"360\"")
        .contains("<title>Most used languages</title>")
        .contains(
            "<desc>Most used languages for octo: TypeScript 45%, Java 20%, Python 12%, Other 23%.</desc>")
        .contains(">Most used languages</text>")
        .contains(">octo</text>")
        .contains(">TypeScript</text>")
        .contains(">45%</text>")
        .contains(">23%</text>")
        .contains("Dec 9, 2026")
        .contains("Repo Growth Monitor ↗")
        .contains("href=\"http://localhost:8082/octo\"")
        .contains("clip-path=\"url(#rgm-languages-bar)\"")
        .doesNotContain("<script")
        .doesNotContain("Partial")
        .doesNotContain("Outdated");
    assertThat(svg).contains("fill=\"" + LanguageColors.color("TypeScript") + "\"");
    assertThat(svg).contains("fill=\"" + LanguageColors.color(null) + "\"");
  }

  @Test
  void barSegmentsFollowExactSharesAndFillTheBar() {
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                items("TypeScript", 4500, "Java", 2000, "Python", 1200),
                other(2300),
                LanguagesBadgeStatus.COMPLETE,
                false));
    String bar = svg.substring(svg.indexOf("<g clip-path"));
    Matcher m =
        Pattern.compile("<rect x=\"([0-9.]+)\" y=\"\\d+\" width=\"([0-9.]+)\" height=\"10\"")
            .matcher(bar);
    List<double[]> segments = new ArrayList<>();
    while (m.find()) {
      segments.add(new double[] {Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))});
    }
    assertThat(segments).hasSize(4);
    assertThat(segments.get(0)[0]).isEqualTo(16.0);
    assertThat(segments.get(0)[1]).isEqualTo(147.6);
    double end = segments.getLast()[0] + segments.getLast()[1];
    assertThat(end).isEqualTo(344.0);
  }

  @Test
  void legendUsesTwoColumnsForShortNamesAndGrowsWithRows() {
    int three =
        height(
            renderer.render(
                model(
                    BadgeTheme.LIGHT,
                    items("A", 5000, "B", 3000, "C", 1000),
                    other(1000),
                    LanguagesBadgeStatus.COMPLETE,
                    false)));
    List<LanguageShareItem> ten = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      ten.add(new LanguageShareItem("L" + i, "#112233", 10 - i, 0.09, 900));
    }
    int eleven =
        height(
            renderer.render(
                model(BadgeTheme.LIGHT, ten, other(1000), LanguagesBadgeStatus.COMPLETE, false)));
    assertThat(eleven).isGreaterThan(three);
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                items("A", 5000, "B", 3000, "C", 1000),
                other(1000),
                LanguagesBadgeStatus.COMPLETE,
                false));
    assertThat(svg).contains("<circle cx=\"21\"").contains("<circle cx=\"193\"");
  }

  @Test
  void longLanguageNamesSwitchToSingleColumnAndWrapInsteadOfClipping() {
    String longName = "Extremely Long Language Name That Would Never Fit In A Half Width Column";
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                items(longName, 6000, "Go", 4000),
                null,
                LanguagesBadgeStatus.COMPLETE,
                false));
    assertThat(svg).doesNotContain("<circle cx=\"193\"");
    assertThat(svg).contains(">Extremely Long Language Name That</text>");
    assertThat(svg).contains("Would Never Fit");
  }

  @Test
  void escapesUntrustedTextAndAttributes() {
    String svg =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.DARK,
                "Most used languages",
                "o<ct>o\"&",
                true,
                "http://x/\"><script>",
                "Dec 9, 2026",
                List.of(
                    new LanguageShareItem("C<script>alert(1)</script>", "#a\"b", 10, 1.0, 10_000)),
                null,
                1,
                1,
                LanguagesBadgeStatus.COMPLETE,
                false));
    assertThat(svg)
        .doesNotContain("<script")
        .doesNotContain("o<ct>o")
        .contains("o&lt;ct&gt;o")
        .contains("C&lt;script&gt;alert(1)&lt;/script&gt;")
        .contains("&quot;");
  }

  @Test
  void hidesOwnerWhenDisabled() {
    String svg =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "octo",
                false,
                "",
                "",
                items("Go", 10_000),
                null,
                1,
                1,
                LanguagesBadgeStatus.COMPLETE,
                false));
    assertThat(svg).doesNotContain(">octo</text>");
  }

  @Test
  void darkThemeUsesDarkPalette() {
    String light =
        renderer.render(
            model(
                BadgeTheme.LIGHT, items("Go", 10_000), null, LanguagesBadgeStatus.COMPLETE, false));
    String dark =
        renderer.render(
            model(
                BadgeTheme.DARK, items("Go", 10_000), null, LanguagesBadgeStatus.COMPLETE, false));
    assertThat(light).contains("#ffffff");
    assertThat(dark).contains("#0d1117").doesNotContain("fill=\"#ffffff\" stroke");
  }

  @Test
  void showsPartialCoverageAndOutdatedMarksInsideTheCard() {
    String svg =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "octo",
                true,
                "",
                "Dec 1, 2026",
                items("Go", 10_000),
                null,
                3,
                4,
                LanguagesBadgeStatus.PARTIAL,
                true));
    assertThat(svg).contains("Partial · 3/4 repositories · Outdated");
    String outdated =
        renderer.render(
            model(
                BadgeTheme.LIGHT, items("Go", 10_000), null, LanguagesBadgeStatus.OUTDATED, true));
    assertThat(outdated).contains(">Outdated</text>").doesNotContain("Partial");
  }

  @Test
  void rendersStateMessagesInsteadOfBar() {
    String collecting =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "octo",
                true,
                "",
                "",
                List.of(),
                null,
                0,
                2,
                LanguagesBadgeStatus.COLLECTING,
                false));
    assertThat(collecting).contains("Collecting language data…").doesNotContain("clipPath");
    String none =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "octo",
                true,
                "",
                "",
                List.of(),
                null,
                0,
                0,
                LanguagesBadgeStatus.EMPTY,
                false));
    assertThat(none).contains("No public repositories with language data");
    String zero =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "octo",
                true,
                "",
                "",
                List.of(),
                null,
                2,
                2,
                LanguagesBadgeStatus.EMPTY,
                false));
    assertThat(zero).contains("No language data in public repositories");
    String partialEmpty =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "octo",
                true,
                "",
                "",
                List.of(),
                null,
                1,
                2,
                LanguagesBadgeStatus.PARTIAL,
                false));
    assertThat(partialEmpty)
        .contains("No language data yet")
        .contains("Partial · 1/2 repositories");
  }

  @Test
  void tinyPositiveSharesReadAsLessThanOneHundredth() {
    String svg =
        renderer.render(
            model(
                BadgeTheme.LIGHT,
                List.of(new LanguageShareItem("Go", "#00add8", 1, 1e-9, 0)),
                null,
                LanguagesBadgeStatus.COMPLETE,
                false));
    assertThat(svg).contains("&lt;0.01%");
  }

  @Test
  void rejectsForeignModels() {
    assertThatThrownBy(() -> renderer.render(new ViewCounterModel(BadgeTheme.LIGHT, "x", 1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void skipsZeroWidthBarSegmentsAndOmitsBlankOwnerAndFooterDate() {
    String svg =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                "",
                true,
                "http://localhost:8082/octo",
                "",
                List.of(
                    new LanguageShareItem("Go", LanguageColors.color("Go"), 10, 1.0, 10_000),
                    new LanguageShareItem("Zero", LanguageColors.color("Zero"), 0, 0.0, 0)),
                null,
                1,
                1,
                LanguagesBadgeStatus.COMPLETE,
                false));
    assertThat(svg).contains(">Go</text>");
    assertThat(svg).doesNotContain(">octo</text>");
    assertThat(svg).doesNotContain("Dec ");
    String bar = svg.substring(svg.indexOf("<g clip-path"));
    Matcher segments =
        Pattern.compile("<rect x=\"([0-9.]+)\" y=\"\\d+\" width=\"([0-9.]+)\" height=\"10\"")
            .matcher(bar);
    assertThat(segments.results().count()).isEqualTo(1);
  }

  @Test
  void collectingDescriptionIncludesBlankOwnerFallback() {
    String svg =
        renderer.render(
            new MostUsedLanguagesModel(
                BadgeTheme.LIGHT,
                null,
                null,
                true,
                "",
                "",
                List.of(),
                null,
                0,
                2,
                LanguagesBadgeStatus.COLLECTING,
                false));
    assertThat(svg).contains("<desc>Most used languages: Collecting.</desc>");
  }

  private static MostUsedLanguagesModel model(
      BadgeTheme theme,
      List<LanguageShareItem> languages,
      LanguageShareItem other,
      LanguagesBadgeStatus status,
      boolean stale) {
    return new MostUsedLanguagesModel(
        theme,
        null,
        "octo",
        true,
        "http://localhost:8082/octo",
        "Dec 9, 2026",
        languages,
        other,
        3,
        3,
        status,
        stale);
  }

  private static List<LanguageShareItem> items(Object... pairs) {
    List<LanguageShareItem> out = new ArrayList<>();
    for (int i = 0; i < pairs.length; i += 2) {
      int hundredths = (Integer) pairs[i + 1];
      out.add(
          new LanguageShareItem(
              (String) pairs[i],
              LanguageColors.color((String) pairs[i]),
              hundredths,
              hundredths / 10_000.0,
              hundredths));
    }
    return out;
  }

  private static LanguageShareItem other(int hundredths) {
    return new LanguageShareItem(
        "Other", LanguageColors.color(null), hundredths, hundredths / 10_000.0, hundredths);
  }

  private static int height(String svg) {
    Matcher m = Pattern.compile("height=\"(\\d+)\" viewBox").matcher(svg);
    assertThat(m.find()).isTrue();
    return Integer.parseInt(m.group(1));
  }
}
