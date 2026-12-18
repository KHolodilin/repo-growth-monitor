package com.kholodilin.repogrowth.collection.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class JsonParameterEqualityTest {
  @Test
  void sameTreatsNullStoredAsMatchAndRejectsNullNext() {
    assertThat(JsonParameterEquality.same(null, null)).isTrue();
    assertThat(JsonParameterEquality.same(null, "{}")).isTrue();
    assertThat(JsonParameterEquality.same("{}", null)).isFalse();
  }

  @Test
  void sameIgnoresSpacingAndRejectsInvalidJson() {
    assertThat(JsonParameterEquality.same("{\"a\":1}", "{ \"a\" : 1 }")).isTrue();
    assertThat(JsonParameterEquality.same("{", "{}")).isFalse();
    assertThat(JsonParameterEquality.same("{\"a\":1}", "{\"a\":2}")).isFalse();
  }
}
