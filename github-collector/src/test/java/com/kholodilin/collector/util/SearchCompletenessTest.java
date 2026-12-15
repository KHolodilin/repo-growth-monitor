package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.github.SearchObservation;
import java.util.List;
import org.junit.jupiter.api.Test;

/** U26 — incomplete / short pages must not confirm absence. */
class SearchCompletenessTest {
  @Test
  void incompleteFlagBlocksAbsence() {
    SearchObservation data = new SearchObservation(100, true, List.of(hit("1"), hit("2")), null, true);
    assertThat(SearchCompleteness.mayRecordAbsence(data, 50)).isFalse();
  }

  @Test
  void shortPageRelativeToLimitBlocksAbsence() {
    SearchObservation data =
        new SearchObservation(80, false, List.of(hit("1"), hit("2"), hit("3")), null, true);
    assertThat(SearchCompleteness.mayRecordAbsence(data, 50)).isFalse();
  }

  @Test
  void fullPageAllowsAbsence() {
    SearchObservation data =
        new SearchObservation(
            3, false, List.of(hit("1"), hit("2"), hit("3")), null, true);
    assertThat(SearchCompleteness.mayRecordAbsence(data, 50)).isTrue();
  }

  private static SearchObservation.Hit hit(String id) {
    return new SearchObservation.Hit(
        id, "o/r" + id, "o", 1, 0, "Java", null, null, null, null, null, true);
  }
}
