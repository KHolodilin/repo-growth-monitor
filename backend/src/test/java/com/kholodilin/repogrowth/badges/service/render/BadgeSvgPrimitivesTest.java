package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BadgeSvgPrimitivesTest {
  @Test
  void openCardEmitsRootAndRoundedRect() {
    String svg = BadgeSvgPrimitives.openCard(360, 120, 10, "#ffffff", "#d0d7de");
    assertThat(svg)
        .startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\"")
        .contains("width=\"360\"")
        .contains("height=\"120\"")
        .contains("viewBox=\"0 0 360 120\"")
        .contains("rx=\"10\"")
        .contains("fill=\"#ffffff\"")
        .contains("stroke=\"#d0d7de\"");
  }

  @Test
  void textAndEndTextCoverWeightAndNullContentBranches() {
    assertThat(BadgeSvgPrimitives.text(16, 20, 12, "700", "#111", "Hello"))
        .contains("x=\"16\"")
        .contains("y=\"20\"")
        .contains("font-weight=\"700\"")
        .contains("font-family=\"" + BadgeSvgPrimitives.FONT + "\"")
        .contains(">Hello</text>");

    assertThat(BadgeSvgPrimitives.text(8, 10, 11, null, "#666", null))
        .doesNotContain("font-weight")
        .contains("></text>");

    assertThat(BadgeSvgPrimitives.endText(340, 24, 13, "600", "#0969da", "Total"))
        .contains("text-anchor=\"end\"")
        .contains("font-weight=\"600\"")
        .contains(">Total</text>");

    assertThat(BadgeSvgPrimitives.endText(100, 12, 10, null, "#999", null))
        .doesNotContain("font-weight")
        .contains("text-anchor=\"end\"")
        .contains("></text>");
  }
}
