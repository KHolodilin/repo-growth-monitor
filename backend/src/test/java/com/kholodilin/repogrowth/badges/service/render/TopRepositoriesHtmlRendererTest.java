package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class TopRepositoriesHtmlRendererTest {
  private final TopRepositoriesHtmlRenderer renderer = new TopRepositoriesHtmlRenderer();

  @Test
  void documentIsResponsiveGridWithLinkedCards() {
    String html =
        renderer.renderDocument(
            BadgeTestSupport.topModel(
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
        .contains("href=\"http://localhost:8082/northstar/alpha?tab=stats\"")
        .contains("alpha")
        .contains("310");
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
            BadgeTestSupport.topModel(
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

    assertThat(html).contains("class=\"rgm-top__spark\"").contains("<path d=\"");
  }

  @Test
  void autoThemeAddsDarkMediaQuery() {
    String fragment =
        renderer.renderFragment(
            BadgeTestSupport.topModel(
                BadgeTheme.AUTO, "Top repositories", "7d", "o", false, false, false, List.of()));
    assertThat(fragment).contains("prefers-color-scheme: dark");
  }
}
