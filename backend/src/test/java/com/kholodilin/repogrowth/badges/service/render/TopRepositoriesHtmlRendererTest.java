package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class TopRepositoriesHtmlRendererTest {
  private final TopRepositoriesHtmlRenderer renderer = new TopRepositoriesHtmlRenderer();

  @Test
  void documentIsResponsiveGridWithLinkedCards() {
    String html =
        renderer.renderDocument(
            new TopRepositoriesModel(
                BadgeTheme.LIGHT,
                "Top repositories",
                "30d",
                "northstar",
                true,
                true,
                false,
                List.of(
                    new TopRepoItem(
                        1L,
                        "alpha",
                        "First repo",
                        "Java",
                        "#b07219",
                        310,
                        28,
                        310L,
                        "Stars",
                        List.of()),
                    new TopRepoItem(
                        2L, "beta", "", "Go", "#00add8", 12, 1, 12L, "Stars", List.of()))));

    assertThat(html)
        .startsWith("<!DOCTYPE html>")
        .contains("Top repositories (30d)")
        .contains("grid-template-columns:repeat(2")
        .contains("@media (max-width:640px)")
        .contains("grid-template-columns:1fr")
        .contains("href=\"https://github.com/northstar/alpha\"")
        .contains("class=\"rgm-top__name\"")
        .contains("class=\"rgm-top__card\"")
        .contains("First repo")
        .contains("Java")
        .contains("310")
        .contains("28")
        .doesNotContain("class=\"rgm-top__spark\"");
  }

  @Test
  void miniChartsRenderSparklinesFromSeries() {
    List<ChartPoint> spark =
        List.of(
            new ChartPoint(LocalDate.of(2026, 1, 1), 10),
            new ChartPoint(LocalDate.of(2026, 1, 2), 20),
            new ChartPoint(LocalDate.of(2026, 1, 3), 15));
    String html =
        renderer.renderFragment(
            new TopRepositoriesModel(
                BadgeTheme.LIGHT,
                "Top repositories",
                "30d",
                "northstar",
                true,
                true,
                true,
                List.of(
                    new TopRepoItem(
                        1L,
                        "alpha",
                        "First repo",
                        "Java",
                        "#b07219",
                        310,
                        28,
                        310L,
                        "Stars",
                        spark))));

    assertThat(html)
        .contains("class=\"rgm-top__spark\"")
        .contains("viewBox=\"0 0 240 40\"")
        .contains("width=\"100%\"")
        .contains("height=\"40\"")
        .contains("<path d=\"")
        .contains("stroke:var(--accent)");
    int sparkAt = html.indexOf("class=\"rgm-top__spark\"");
    int metaAt = html.indexOf("class=\"rgm-top__meta\"");
    int descAt = html.indexOf("class=\"rgm-top__desc\"");
    assertThat(descAt).isLessThan(sparkAt);
    assertThat(sparkAt).isLessThan(metaAt);
  }

  @Test
  void autoThemeAddsDarkMediaQuery() {
    String fragment =
        renderer.renderFragment(
            new TopRepositoriesModel(
                BadgeTheme.AUTO,
                "Top repositories",
                "7d",
                "o",
                false,
                false,
                false,
                List.of()));
    assertThat(fragment)
        .contains("prefers-color-scheme: dark")
        .contains("Top repositories (7d)")
        .doesNotContain("<!DOCTYPE");
  }
}
