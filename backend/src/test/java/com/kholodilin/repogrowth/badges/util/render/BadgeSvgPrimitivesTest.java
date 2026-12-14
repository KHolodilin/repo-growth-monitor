package com.kholodilin.repogrowth.badges.util.render;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BadgeSvgPrimitivesTest {
  @Test
  void openCardEmitsExactRootAndInsetRect() {
    assertThat(BadgeSvgPrimitives.openCard(360, 120, 10, "#ffffff", "#d0d7de"))
        .isEqualTo(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\""
                + " width=\"360\" height=\"120\" viewBox=\"0 0 360 120\">"
                + "<rect x=\"0.5\" y=\"0.5\" width=\"359\" height=\"119\" rx=\"10\""
                + " fill=\"#ffffff\" stroke=\"#d0d7de\"/>");

    assertThat(BadgeSvgPrimitives.openCard(100, 50, 0, "#0d1117", "#30363d"))
        .isEqualTo(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\""
                + " width=\"100\" height=\"50\" viewBox=\"0 0 100 50\">"
                + "<rect x=\"0.5\" y=\"0.5\" width=\"99\" height=\"49\" rx=\"0\""
                + " fill=\"#0d1117\" stroke=\"#30363d\"/>");
  }

  @Test
  void openCardOmitsBlankAccessibleNamesAndEscapesPresentOnes() {
    assertThat(BadgeSvgPrimitives.openCard(10, 10, 2, "#fff", "#000", null, null))
        .doesNotContain("<title>")
        .doesNotContain("<desc>");
    assertThat(BadgeSvgPrimitives.openCard(10, 10, 2, "#fff", "#000", "  ", "\t"))
        .doesNotContain("<title>")
        .doesNotContain("<desc>");
    assertThat(BadgeSvgPrimitives.openCard(10, 10, 2, "#fff", "#000", "A<b>", "C&D"))
        .contains("<title>A&lt;b&gt;</title>")
        .contains("<desc>C&amp;D</desc>");
    assertThat(BadgeSvgPrimitives.openCard(10, 10, 2, "#fff", "#000", "Title", null))
        .contains("<title>Title</title>")
        .doesNotContain("<desc>");
    assertThat(BadgeSvgPrimitives.openCard(10, 10, 2, "#fff", "#000", null, "Desc"))
        .doesNotContain("<title>")
        .contains("<desc>Desc</desc>");
  }

  @Test
  void textAndEndTextExactWeightAndNullContentBranches() {
    String font = BadgeSvgPrimitives.FONT;
    assertThat(BadgeSvgPrimitives.text(16, 20, 12, "700", "#111", "Hello"))
        .isEqualTo(
            "<text x=\"16\" y=\"20\" font-family=\""
                + font
                + "\" font-size=\"12\" font-weight=\"700\" fill=\"#111\">Hello</text>");

    assertThat(BadgeSvgPrimitives.text(8, 10, 11, null, "#666", null))
        .isEqualTo(
            "<text x=\"8\" y=\"10\" font-family=\""
                + font
                + "\" font-size=\"11\" fill=\"#666\"></text>");

    assertThat(BadgeSvgPrimitives.text(1, 2, 9, null, "#abc", "a&b"))
        .isEqualTo(
            "<text x=\"1\" y=\"2\" font-family=\""
                + font
                + "\" font-size=\"9\" fill=\"#abc\">a&amp;b</text>");

    assertThat(BadgeSvgPrimitives.endText(340, 24, 13, "600", "#0969da", "Total"))
        .isEqualTo(
            "<text x=\"340\" y=\"24\" text-anchor=\"end\" font-family=\""
                + font
                + "\" font-size=\"13\" font-weight=\"600\" fill=\"#0969da\">Total</text>");

    assertThat(BadgeSvgPrimitives.endText(100, 12, 10, null, "#999", null))
        .isEqualTo(
            "<text x=\"100\" y=\"12\" text-anchor=\"end\" font-family=\""
                + font
                + "\" font-size=\"10\" fill=\"#999\"></text>");

    assertThat(BadgeSvgPrimitives.endText(50, 8, 11, null, "#123", "<x>"))
        .isEqualTo(
            "<text x=\"50\" y=\"8\" text-anchor=\"end\" font-family=\""
                + font
                + "\" font-size=\"11\" fill=\"#123\">&lt;x&gt;</text>");
  }
}
