package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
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
        .contains("28");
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
