package com.kholodilin.repogrowth.badges.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class EmbedCodeExporterTest {
  private final EmbedCodeExporter exporter =
      new EmbedCodeExporter(
          new AppSettings("UTC", "https://app.example", null),
          new BadgesSettings(null, 60, Duration.ofMinutes(1), 1000, 30));

  @ParameterizedTest
  @EnumSource(BadgeType.class)
  void readmeMarkdownIsImageSvgNeverIframeOrWidgetHtmlForEveryType(BadgeType type) {
    for (BadgeTheme theme : new BadgeTheme[] {BadgeTheme.LIGHT, BadgeTheme.DARK, BadgeTheme.AUTO}) {
      String md = exporter.markdown(badge(type, theme, "id-" + type.name().toLowerCase()));
      assertThat(md)
          .as("%s %s", type, theme)
          .contains("image.svg")
          .doesNotContain("<iframe")
          .doesNotContain("widget.html")
          .doesNotContain("width=\"100%\"");
      assertThat(md.contains("<img") || md.contains("!["))
          .as("%s %s must use img or markdown image", type, theme)
          .isTrue();
    }
  }

  @ParameterizedTest
  @MethodSource("concreteThemes")
  void nonAutoTypesUseMarkdownImageExceptPortfolioUsesHtmlImg(BadgeTheme theme) {
    for (BadgeType type : BadgeType.values()) {
      if (type == BadgeType.PORTFOLIO_GROWTH) {
        continue;
      }
      String md = exporter.markdown(badge(type, theme, "x"));
      assertThat(md)
          .startsWith("[![")
          .contains("/image.svg?theme=" + theme.name().toLowerCase())
          .doesNotContain("<iframe")
          .doesNotContain("widget.html");
    }
  }

  static Stream<BadgeTheme> concreteThemes() {
    return Stream.of(BadgeTheme.LIGHT, BadgeTheme.DARK);
  }

  @Test
  void buildsAutoPicturePortfolioAndTopImageMarkdownWithoutWidthPercent() {
    String autoProfile = exporter.markdown(badge(BadgeType.PROFILE, BadgeTheme.AUTO, "abc"));
    assertThat(autoProfile)
        .isEqualTo(
            "<a href=\"https://app.example/go/abc\"><picture>"
                + "<source media=\"(prefers-color-scheme: dark)\" srcset=\""
                + "https://app.example/api/v1/badges/abc/image.svg?theme=dark\">"
                + "<img src=\"https://app.example/api/v1/badges/abc/image.svg?theme=light\" "
                + "alt=\"Profile stats\"></picture></a>")
        .doesNotContain("width=\"100%\"");

    String autoPortfolio =
        exporter.markdown(badge(BadgeType.PORTFOLIO_GROWTH, BadgeTheme.AUTO, "pf"));
    assertThat(autoPortfolio)
        .isEqualTo(
            "<a href=\"https://app.example/go/pf\"><picture>"
                + "<source media=\"(prefers-color-scheme: dark)\" srcset=\""
                + "https://app.example/api/v1/badges/pf/image.svg?theme=dark\">"
                + "<img src=\"https://app.example/api/v1/badges/pf/image.svg?theme=light\" "
                + "alt=\"Portfolio star growth\"></picture></a>")
        .doesNotContain("width=\"100%\"");

    String lightProfile = exporter.markdown(badge(BadgeType.PROFILE, BadgeTheme.LIGHT, "abc"));
    assertThat(lightProfile)
        .isEqualTo(
            "[![Profile stats](https://app.example/api/v1/badges/abc/image.svg?theme=light)]"
                + "(https://app.example/go/abc)");

    String portfolioDark =
        exporter.markdown(badge(BadgeType.PORTFOLIO_GROWTH, BadgeTheme.DARK, "pf"));
    assertThat(portfolioDark)
        .isEqualTo(
            "<a href=\"https://app.example/go/pf\"><img src=\""
                + "https://app.example/api/v1/badges/pf/image.svg?theme=dark\" "
                + "alt=\"Portfolio star growth\"></a>")
        .doesNotContain("width=\"100%\"");

    String portfolioLight =
        exporter.markdown(badge(BadgeType.PORTFOLIO_GROWTH, BadgeTheme.LIGHT, "pf2"));
    assertThat(portfolioLight)
        .isEqualTo(
            "<a href=\"https://app.example/go/pf2\"><img src=\""
                + "https://app.example/api/v1/badges/pf2/image.svg?theme=light\" "
                + "alt=\"Portfolio star growth\"></a>")
        .doesNotContain("width=\"100%\"");

    String top = exporter.markdown(badge(BadgeType.TOP_REPOSITORIES, BadgeTheme.LIGHT, "top"));
    assertThat(top)
        .isEqualTo(
            "[![Top repositories](https://app.example/api/v1/badges/top/image.svg?theme=light)]"
                + "(https://app.example/go/top)")
        .doesNotContain("<iframe")
        .doesNotContain("widget.html")
        .doesNotContain("width=\"100%\"");

    String topAuto = exporter.markdown(badge(BadgeType.TOP_REPOSITORIES, BadgeTheme.AUTO, "top2"));
    assertThat(topAuto)
        .contains("<img src=\"https://app.example/api/v1/badges/top2/image.svg?theme=light\"")
        .contains("srcset=\"https://app.example/api/v1/badges/top2/image.svg?theme=dark\"")
        .contains("alt=\"Top repositories\"")
        .doesNotContain("<iframe")
        .doesNotContain("widget.html")
        .doesNotContain("width=\"100%\"");

    String repo = exporter.markdown(badge(BadgeType.REPOSITORY, BadgeTheme.DARK, "repo"));
    assertThat(repo)
        .isEqualTo(
            "[![Repository stats](https://app.example/api/v1/badges/repo/image.svg?theme=dark)]"
                + "(https://app.example/go/repo)");
  }

  @Test
  void baseUrlOverrideBlankAppAndThemeQueryRules() {
    EmbedCodeExporter blankApp =
        new EmbedCodeExporter(
            new AppSettings("UTC", "  ", null),
            new BadgesSettings(null, 60, Duration.ofMinutes(1), 1000, 30));
    assertThat(blankApp.baseUrl()).isEmpty();
    assertThat(blankApp.redirectUrl("abc")).isEqualTo("/go/abc");
    assertThat(blankApp.imageUrl("abc", BadgeTheme.AUTO)).isEqualTo("/api/v1/badges/abc/image.svg");
    assertThat(blankApp.imageUrl("abc", null)).isEqualTo("/api/v1/badges/abc/image.svg");
    assertThat(blankApp.widgetUrl("abc", BadgeTheme.LIGHT))
        .isEqualTo("/api/v1/badges/abc/widget.html?theme=light");

    EmbedCodeExporter overridden =
        new EmbedCodeExporter(
            new AppSettings("UTC", "https://ignored.example/", null),
            new BadgesSettings("https://cdn.example/", 60, Duration.ofMinutes(1), 1000, 30));
    assertThat(overridden.baseUrl()).isEqualTo("https://cdn.example");
    assertThat(overridden.redirectUrl("xyz")).isEqualTo("https://cdn.example/go/xyz");
    assertThat(overridden.imageUrl("xyz", BadgeTheme.LIGHT))
        .isEqualTo("https://cdn.example/api/v1/badges/xyz/image.svg?theme=light");
    assertThat(overridden.widgetUrl("xyz", BadgeTheme.DARK))
        .isEqualTo("https://cdn.example/api/v1/badges/xyz/widget.html?theme=dark");

    EmbedCodeExporter blankOverride =
        new EmbedCodeExporter(
            new AppSettings("UTC", "https://app.example/", null),
            new BadgesSettings("   ", 60, Duration.ofMinutes(1), 1000, 30));
    assertThat(blankOverride.baseUrl()).isEqualTo("https://app.example");
  }

  private static BadgeRecord badge(BadgeType type, BadgeTheme theme, String publicId) {
    return new BadgeRecord(
        1L,
        publicId,
        9L,
        null,
        null,
        type,
        theme,
        Period.D30,
        "{}",
        true,
        0L,
        0L,
        0L,
        Instant.EPOCH,
        Instant.EPOCH);
  }
}
