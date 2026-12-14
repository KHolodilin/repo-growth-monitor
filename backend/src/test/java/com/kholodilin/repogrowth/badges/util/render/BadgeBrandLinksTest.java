package com.kholodilin.repogrowth.badges.util.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import org.junit.jupiter.api.Test;

class BadgeBrandLinksTest {
  @Test
  void ownerAndRepositoryPagesHandleBlankInputsAndTrailingSlashes() {
    assertThat(BadgeBrandLinks.ownerPage("https://rgm.example/", null))
        .isEqualTo("https://rgm.example");
    assertThat(BadgeBrandLinks.ownerPage("https://rgm.example/", "  "))
        .isEqualTo("https://rgm.example");
    assertThat(BadgeBrandLinks.ownerPage(null, "acme")).isEqualTo("/acme");
    assertThat(BadgeBrandLinks.ownerPage("  ", "acme")).isEqualTo("/acme");
    assertThat(BadgeBrandLinks.ownerPage("https://rgm.example", "acme"))
        .isEqualTo("https://rgm.example/acme");

    assertThat(BadgeBrandLinks.repositoryPage("https://rgm.example", null, "demo"))
        .isEqualTo("https://rgm.example");
    assertThat(BadgeBrandLinks.repositoryPage("https://rgm.example/", "acme", null))
        .isEqualTo("https://rgm.example/acme");
    assertThat(BadgeBrandLinks.repositoryPage("https://rgm.example", "acme", "  "))
        .isEqualTo("https://rgm.example/acme");
    assertThat(BadgeBrandLinks.repositoryPage("https://rgm.example", "acme", "demo"))
        .isEqualTo("https://rgm.example/acme/demo");
  }

  @Test
  void tabPagesAndPublicBaseRecoveryCoverTrafficAndStats() {
    assertThat(
            BadgeBrandLinks.repositoryTabPage(
                "https://rgm.example", "acme", "demo", BadgeMetric.VIEWS))
        .endsWith("?tab=traffic");
    assertThat(
            BadgeBrandLinks.repositoryTabPage(
                "https://rgm.example", "acme", "demo", BadgeMetric.STARS))
        .endsWith("?tab=stats");
    assertThat(BadgeBrandLinks.repositoryTabPage("https://rgm.example", "acme", "demo", null))
        .endsWith("?tab=stats");

    assertThat(BadgeBrandLinks.publicBaseFromOwnerPage(null, "acme")).isEmpty();
    assertThat(BadgeBrandLinks.publicBaseFromOwnerPage("  ", "acme")).isEmpty();
    assertThat(BadgeBrandLinks.publicBaseFromOwnerPage("https://rgm.example/acme", "acme"))
        .isEqualTo("https://rgm.example");
    assertThat(BadgeBrandLinks.publicBaseFromOwnerPage("https://rgm.example/other/", null))
        .isEqualTo("https://rgm.example/other");
    assertThat(BadgeBrandLinks.publicBaseFromOwnerPage("https://rgm.example/acme", "  "))
        .isEqualTo("https://rgm.example/acme");
  }

  @Test
  void footerLinkEscapesHrefAndKeepsBrandLabel() {
    String html = BadgeBrandLinks.footerLink(null, 10, 20, "#111", "sans-serif");
    assertThat(html).contains("href=\"\"").contains(BadgeBrandLinks.FOOTER_LABEL);
    assertThat(BadgeBrandLinks.footerLink("https://rgm.example", 1, 2, "#000", "mono"))
        .contains("https://rgm.example");
  }
}
