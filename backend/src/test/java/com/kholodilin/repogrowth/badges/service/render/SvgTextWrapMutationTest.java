package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.util.SvgTextWrap;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SvgTextWrapMutationTest {
  @Test
  void wrapsHardSplitsAndEllipsizesOverflow() {
    assertThat(SvgTextWrap.wrap(null, 10, 2)).isEmpty();
    assertThat(SvgTextWrap.wrap("   ", 10, 2)).isEmpty();
    assertThat(SvgTextWrap.wrap("hello", 0, 2)).isEmpty();
    assertThat(SvgTextWrap.wrap("hello", 10, 0)).isEmpty();

    assertThat(SvgTextWrap.wrap("one two three", 7, 2)).containsExactly("one two", "three");
    assertThat(SvgTextWrap.wrap("abcdefghij", 4, 2)).containsExactly("abcd", "e...");
    assertThat(SvgTextWrap.wrap("  spaced   words  ", 20, 1)).containsExactly("spaced words");
    assertThat(SvgTextWrap.wrap("tiny", 10, 3)).containsExactly("tiny");
    assertThat(SvgTextWrap.wrap("a b c d e f", 3, 2)).containsExactly("a b", "...");
    assertThat(SvgTextWrap.wrap("verylongtoken", 5, 1)).containsExactly("ve...");
  }
}
