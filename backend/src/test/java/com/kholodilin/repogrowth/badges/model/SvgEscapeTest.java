package com.kholodilin.repogrowth.badges.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SvgEscapeTest {
  @Test
  void escapesMarkupAndNormalizesWhitespaceControls() {
    assertThat(SvgEscape.text(null)).isEmpty();
    assertThat(SvgEscape.text("")).isEmpty();
    assertThat(SvgEscape.text("a&b<c>\"d'e")).isEqualTo("a&amp;b&lt;c&gt;&quot;d&apos;e");
    assertThat(SvgEscape.text("line\nbreak\ttab")).isEqualTo("line break tab");
    assertThat(SvgEscape.text("ok\u0001x")).isEqualTo("okx");
    assertThat(SvgEscape.attr("x\"y")).isEqualTo("x&quot;y");
  }
}
